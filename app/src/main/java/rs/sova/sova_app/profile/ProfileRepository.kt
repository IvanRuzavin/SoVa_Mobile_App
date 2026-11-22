package rs.sova.sova_app.profile

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min

data class Profile(val uid: String, val name: String, val avatar: ImageBitmap?)

/**
 * profiles/{uid}: { name, avatar (base64 JPEG, 256 px) }.
 * Photos are stored inline because Firebase Storage needs the Blaze plan; ~20 KB per photo is fine.
 */
class ProfileRepository(private val db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
    private val profiles = db.collection("profiles")

    private data class Raw(val uid: String, val name: String, val avatar: String?)

    fun observeAll(): Flow<Map<String, Profile>> = callbackFlow {
        val registration = profiles.addSnapshotListener { snapshot, _ ->
            trySend(snapshot?.documents.orEmpty().map { Raw(it.id, it.getString("name").orEmpty(), it.getString("avatar")) })
        }
        awaitClose { registration.remove() }
    }.map { list ->
        list.associate { raw -> raw.uid to Profile(raw.uid, raw.name, raw.avatar?.let(::decode)) }
    }.flowOn(Dispatchers.Default)

    /** Creates my profile with a default name the first time. */
    suspend fun ensureProfile(uid: String, defaultName: String) {
        try {
            val doc = profiles.document(uid).get().await()
            if (doc.getString("name").isNullOrBlank()) {
                profiles.document(uid).set(mapOf("name" to defaultName), SetOptions.merge())
            }
        } catch (_: Exception) {
            // Offline: try again next launch.
        }
    }

    fun setName(uid: String, name: String) {
        profiles.document(uid).set(mapOf("name" to name.trim()), SetOptions.merge())
    }

    suspend fun setAvatar(uid: String, contentResolver: ContentResolver, uri: Uri) {
        val base64 = withContext(Dispatchers.Default) { encodeSquare(contentResolver, uri) }
        profiles.document(uid).set(mapOf("avatar" to base64), SetOptions.merge())
    }

    fun removeAvatar(uid: String) {
        profiles.document(uid).set(mapOf("avatar" to null), SetOptions.merge())
    }

    private fun decode(base64: String): ImageBitmap? = runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

    /** Center-crops to a square and scales to 256 px JPEG. */
    private fun encodeSquare(contentResolver: ContentResolver, uri: Uri): String {
        val source = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
            val shortSide = min(info.size.width, info.size.height)
            if (shortSide > 1024) {
                val scale = 1024f / shortSide
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val side = min(source.width, source.height)
        val cropped = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, AVATAR_SIZE, AVATAR_SIZE, true)
        val bytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
            out.toByteArray()
        }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private companion object {
        const val AVATAR_SIZE = 256
    }
}
