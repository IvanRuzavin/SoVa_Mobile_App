package rs.sova.sova_app.shopping

import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

/**
 * Firestore layout:
 *   shopping/{listId}/products/{productId}
 *   shopping/{listId}/trips/{tripId}   { date, total, by, items: [{ productId, name, category, price }] }
 *
 * Writes are NOT awaited on purpose: Firestore applies them to the local cache instantly
 * (the snapshot listener fires right away) and syncs when online. Awaiting would hang
 * in a store with bad signal. Failures are reported through the returned [Task].
 */
class ShoppingRepository(
    db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    listId: String = DEFAULT_LIST_ID,
) {
    private val firestore = db
    private val products = db.collection("shopping").document(listId).collection("products")
    private val trips = db.collection("shopping").document(listId).collection("trips")

    fun observeProducts(): Flow<List<Product>> = callbackFlow {
        val registration = products.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            val docs = snapshot?.documents.orEmpty()
            migrateLegacy(docs)
            trySend(docs.map { it.toProduct() })
        }
        awaitClose { registration.remove() }
    }

    fun observeTrips(): Flow<List<Trip>> = callbackFlow {
        val registration = trips.orderBy("date", Query.Direction.DESCENDING).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            trySend(snapshot?.documents.orEmpty().map { it.toTrip() })
        }
        awaitClose { registration.remove() }
    }

    /** One-time rename of English starter products/categories from before the app was translated. */
    private fun migrateLegacy(docs: List<DocumentSnapshot>) {
        val updates = docs.mapNotNull { doc ->
            val changes = buildMap<String, Any> {
                legacyProductNames[doc.getString("name")]?.let { put("name", it) }
                Categories.legacy[doc.getString("category")]?.let { put("category", it) }
            }
            if (changes.isEmpty()) null else doc.reference to changes
        }
        if (updates.isEmpty()) return
        val batch = firestore.batch()
        updates.forEach { (ref, changes) -> batch.update(ref, changes) }
        batch.commit()
    }

    fun save(product: Product): Task<*> =
        if (product.id.isEmpty()) products.add(product.toMap())
        else products.document(product.id).set(product.toMap(), SetOptions.merge())

    fun update(id: String, vararg fields: Pair<String, Any>): Task<Void> =
        products.document(id).update(mapOf(*fields, "updatedAt" to FieldValue.serverTimestamp()))

    fun delete(id: String): Task<Void> = products.document(id).delete()

    /**
     * Saves the trip with prices, takes bought items off the list (remembering their price)
     * and deletes one-off products.
     */
    fun finishTrip(bought: List<Pair<Product, Long?>>, total: Long, by: String): Task<Void> {
        val batch = firestore.batch()
        batch.set(
            trips.document(),
            mapOf(
                "date" to Timestamp.now(),
                "total" to total,
                "by" to by,
                "items" to bought.map { (p, price) ->
                    mapOf("productId" to p.id, "name" to p.name, "category" to p.category, "price" to price)
                },
            ),
        )
        bought.forEach { (p, price) ->
            val ref = products.document(p.id)
            if (p.oneOff) {
                batch.delete(ref)
            } else {
                val fields = mutableMapOf<String, Any>(
                    "needed" to false, "bought" to false, "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (price != null) fields["lastPrice"] = price
                batch.update(ref, fields)
            }
        }
        return batch.commit()
    }

    fun deleteTrip(id: String): Task<Void> = trips.document(id).delete()

    /**
     * Puts [items] on the "Купить" list: existing products (matched by name, case-insensitive) are
     * ticked as needed, missing ones are added to the catalog. Returns how many were new.
     */
    suspend fun markNeeded(items: List<ShoppingNeed>): Int {
        val existing = products.get().await().documents
            .associateBy { (legacyProductNames[it.getString("name")] ?: it.getString("name")).orEmpty().trim().lowercase() }
        val batch = firestore.batch()
        var added = 0
        items.forEach { item ->
            val doc = existing[item.name.trim().lowercase()]
            if (doc != null) {
                val fields = mutableMapOf<String, Any>("needed" to true, "bought" to false, "updatedAt" to FieldValue.serverTimestamp())
                if (doc.getString("quantity").isNullOrBlank() || doc.getBoolean("needed") != true) fields["quantity"] = item.note
                batch.update(doc.reference, fields)
            } else {
                added++
                batch.set(products.document(), Product(name = item.name, category = item.category, quantity = item.note, needed = true).toMap())
            }
        }
        batch.commit()
        return added
    }

    fun addAll(items: List<Product>): Task<Void> {
        val batch = firestore.batch()
        items.forEach { batch.set(products.document(), it.toMap()) }
        return batch.commit()
    }

    private fun Product.toMap(): Map<String, Any?> = mapOf(
        "name" to name.trim(),
        "category" to category,
        "quantity" to quantity.trim(),
        "needed" to needed,
        "bought" to bought,
        "oneOff" to oneOff,
        "lastPrice" to lastPrice,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun DocumentSnapshot.toProduct() = Product(
        id = id,
        name = getString("name").let { legacyProductNames[it] ?: it.orEmpty() },
        category = getString("category").let { Categories.legacy[it] ?: it ?: Categories.OTHER },
        quantity = getString("quantity").orEmpty(),
        needed = getBoolean("needed") ?: false,
        bought = getBoolean("bought") ?: false,
        oneOff = getBoolean("oneOff") ?: false,
        lastPrice = getLong("lastPrice"),
    )

    private fun DocumentSnapshot.toTrip() = Trip(
        id = id,
        date = getTimestamp("date")?.toDate() ?: Date(),
        total = getLong("total") ?: 0,
        by = getString("by").orEmpty(),
        items = (get("items") as? List<*>).orEmpty().mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            TripItem(
                productId = m["productId"] as? String ?: "",
                name = m["name"] as? String ?: "",
                category = m["category"] as? String ?: Categories.OTHER,
                price = (m["price"] as? Number)?.toLong(),
            )
        },
    )

    companion object {
        const val DEFAULT_LIST_ID = "us"
    }
}
