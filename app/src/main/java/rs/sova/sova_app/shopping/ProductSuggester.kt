package rs.sova.sova_app.shopping

import org.json.JSONArray
import org.json.JSONObject
import rs.sova.sova_app.backend.Backend

/** Asks Claude (via the optional backend) for a product's category. */
object ProductSuggester {
    val isAvailable: Boolean get() = Backend.isConfigured

    suspend fun suggestCategory(name: String): String {
        val response = Backend.post(
            "/suggest-product",
            JSONObject()
                .put("name", name)
                .put("categories", JSONArray(Categories.all))
                // The backend still accepts a shop list; shops are no longer shown in the app.
                .put("shops", JSONArray(listOf("Maxi", "Lidl", "Aman", "IDEA"))),
        )
        return response.optString("category").takeIf { it in Categories.all } ?: Categories.OTHER
    }
}
