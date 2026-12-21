package rs.sova.sova_app.digiframe

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** Firestore: digiframe/control (app → frame) and digiframe/status (frame → app). */
class DigiFrameRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private val control get() = db.collection("digiframe").document("control")
    private val status get() = db.collection("digiframe").document("status")

    fun observeControl(): Flow<FrameControl?> = observe(control) { doc ->
        FrameControl(
            mode = doc.getLong("mode")?.toInt() ?: FrameMode.Clock.id,
            message = doc.getString("message").orEmpty(),
            picture = doc.getLong("picture")?.toInt() ?: FramePicture.Heart.id,
            brightness = doc.getLong("brightness")?.toInt() ?: BRIGHTNESS_AUTO,
            seq = doc.getLong("seq") ?: 0,
        )
    }

    fun observeStatus(): Flow<FrameStatus?> = observe(status) { doc ->
        FrameStatus(
            mode = doc.getLong("mode")?.toInt() ?: FrameMode.Clock.id,
            message = doc.getString("message").orEmpty(),
            picture = doc.getLong("picture")?.toInt() ?: FramePicture.Heart.id,
            brightness = doc.getLong("brightness")?.toInt() ?: 100,
            ackSeq = doc.getLong("ackSeq") ?: -1,
            lastSeen = doc.getTimestamp("lastSeen")?.toDate(),
            safePacing = doc.getBoolean("safePacing") ?: false,
            firmware = doc.getString("fw").orEmpty(),
        )
    }

    /** Writes the whole desired state; seq goes up by one so the frame applies it. */
    suspend fun send(next: FrameControl, byUid: String) {
        control.set(
            mapOf(
                "mode" to next.mode,
                "message" to next.message,
                "picture" to next.picture,
                "brightness" to next.brightness,
                "seq" to FieldValue.increment(1),
                "updatedAt" to FieldValue.serverTimestamp(),
                "by" to byUid,
            ),
            SetOptions.merge(),
        ).await()
    }

    private fun <T> observe(ref: com.google.firebase.firestore.DocumentReference, map: (DocumentSnapshot) -> T): Flow<T?> =
        callbackFlow {
            val registration = ref.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.takeIf { it.exists() }?.let(map))
            }
            awaitClose { registration.remove() }
        }
}
