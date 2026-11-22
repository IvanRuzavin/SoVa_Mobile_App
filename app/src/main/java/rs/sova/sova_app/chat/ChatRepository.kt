package rs.sova.sova_app.chat

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

data class Message(
    val id: String,
    val text: String,
    val senderId: String,
    val senderName: String,
    /** Null while the server timestamp is still pending (message just sent, offline). */
    val createdAt: Date?,
)

/**
 * Firestore layout: chats/{chatId}/messages/{messageId}
 *   { text, senderId, senderName, createdAt (server timestamp) }
 */
class ChatRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val chatId: String = DEFAULT_CHAT_ID,
) {
    private val messages get() = db.collection("chats").document(chatId).collection("messages")

    fun observeMessages(limit: Long = 300): Flow<List<Message>> = callbackFlow {
        val registration = messages
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limitToLast(limit)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val list = snapshot?.documents.orEmpty().map { doc ->
                    Message(
                        id = doc.id,
                        text = doc.getString("text").orEmpty(),
                        senderId = doc.getString("senderId").orEmpty(),
                        senderName = doc.getString("senderName").orEmpty(),
                        // Estimate pending server timestamps so new messages show up immediately.
                        createdAt = doc.getTimestamp(
                            "createdAt",
                            com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )?.toDate(),
                    )
                }
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    suspend fun send(text: String, senderId: String, senderName: String) {
        messages.add(
            mapOf(
                "text" to text,
                "senderId" to senderId,
                "senderName" to senderName,
                "createdAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    companion object {
        const val DEFAULT_CHAT_ID = "us"
    }
}
