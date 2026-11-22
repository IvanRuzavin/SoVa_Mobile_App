package rs.sova.sova_app.backend

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import rs.sova.sova_app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL

class BackendException(message: String) : Exception(message)

/**
 * Calls the Cloudflare Worker in backend/ (which talks to Claude).
 * Authenticated with the signed-in user's Firebase ID token.
 */
object Backend {
    val isConfigured: Boolean get() = BuildConfig.BACKEND_URL.isNotBlank()

    suspend fun post(path: String, body: JSONObject): JSONObject {
        if (!isConfigured) throw BackendException("AI backend is not configured (sova.backendUrl in local.properties)")
        val user = FirebaseAuth.getInstance().currentUser ?: throw BackendException("Not signed in")
        val token = user.getIdToken(false).await().token ?: throw BackendException("No auth token")

        return withContext(Dispatchers.IO) {
            val connection = URL(BuildConfig.BACKEND_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 15_000
                connection.readTimeout = 120_000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val message = runCatching { JSONObject(text).getString("error") }.getOrNull()
                    throw BackendException(message ?: "Server error ($code)")
                }
                JSONObject(text)
            } catch (e: java.io.IOException) {
                throw BackendException("Network error: ${e.localizedMessage}")
            } finally {
                connection.disconnect()
            }
        }
    }
}
