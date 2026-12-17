package id.unsri.musiwatch.auth

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
data class LoginRequest(
    val username: String,
    val password: String
)

@Serializable
data class LoginResponse(
    val access_token: String,
    val token_type: String,
    val expires_in: Int
)

class AuthApi(
    private val client: OkHttpClient,
    private val baseUrl: String
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun login(username: String, password: String): LoginResponse {
        val body = json.encodeToString(
            LoginRequest.serializer(),
            LoginRequest(username, password)
        ).toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url("$baseUrl/v1/auth/login")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Login gagal: HTTP ${response.code}")
            }

            return json.decodeFromString(
                LoginResponse.serializer(),
                response.body?.string()
                    ?: throw IOException("Respons login kosong")
            )
        }
    }
}
