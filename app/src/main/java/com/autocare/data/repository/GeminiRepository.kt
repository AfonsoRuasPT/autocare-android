package com.autocare.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

object GeminiRepository {

    // Chave lida do local.properties (GEMINI_API_KEY) via BuildConfig — nunca versionar
    private val apiKey = com.autocare.BuildConfig.GEMINI_API_KEY

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    data class ReceiptData(
        val problem: String = "",
        val cost: Double = 0.0,
        val shop: String = ""
    )

    /**
     * Analyzes a receipt image using Gemini API or falls back to mock logic if the key is default.
     */
    suspend fun analyzeReceipt(context: Context, imageUri: Uri): ReceiptData = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            // Simulated AI processing delay
            delay(2000L)
            
            // Return high-quality mock data matching receipt structures
            val mockProblems = listOf("Clutch Replacement", "Brake Pad Replacement", "Oil Change & Filters", "Suspension Alignment")
            val mockShops = listOf("Precision Auto Clinic", "QuickFix Garage", "Master Mechanic Center", "Elite Car Services")
            val mockCosts = listOf(280.00, 120.0, 75.50, 150.00)
            
            val index = (0..3).random()
            return@withContext ReceiptData(
                problem = mockProblems[index],
                cost = mockCosts[index],
                shop = mockShops[index]
            )
        }

        try {
            val base64Image = uriToBase64(context, imageUri)
                ?: return@withContext ReceiptData("Failed to read image", 0.0, "Unknown")

            val prompt = "Extract details from this mechanical repair receipt. " +
                    "Output ONLY a valid JSON object matching this schema: " +
                    "{\"problem\": \"string detailing problem\", \"cost\": 0.00, \"shop\": \"string name of shop\"}. " +
                    "Do not output markdown code blocks (like ```json), no other characters or text."

            // Build request body
            val partPrompt = JSONObject().put("text", prompt)
            val partImage = JSONObject().put("inlineData", JSONObject()
                .put("mimeType", getMimeType())
                .put("data", base64Image)
            )

            val messagesArray = JSONArray().put(
                JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(partPrompt).put(partImage))
            )

            val requestBody = JSONObject()
                .put("contents", messagesArray)
                .toString()

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                .addHeader("Content-Type", "application/json")
                .post(requestBody.toRequestBody("application/json".toMediaTypeOrNull()))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw Exception("API Error: ${response.code} - ${response.message}")
                }

                val responseBody = response.body?.string() ?: throw Exception("Empty Response")
                val json = JSONObject(responseBody)
                val text = json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()

                // Parse the inner JSON returned by Gemini
                val cleanJsonText = cleanJsonResponse(text)
                return@withContext Gson().fromJson(cleanJsonText, ReceiptData::class.java)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            // Graceful fallback to simulated result instead of hard crashing
            return@withContext ReceiptData("AI Scan Failed: ${e.localizedMessage}", 0.0, "Manual Entry Required")
        }
    }

    /**
     * Sends a car-context question to Gemini and returns the text response.
     * @param systemContext  Car data + maintenance history injected as context
     * @param history        Previous turns: Pair(text, isUser)
     * @param userMessage    The new user message to send
     */
    suspend fun askCarQuestion(
        systemContext: String,
        history: List<Pair<String, Boolean>>,
        userMessage: String
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext "Chave de API não configurada."

        try {
            val contentsArray = JSONArray()

            // Inject system context as first user turn + model ack
            contentsArray.put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", systemContext)))
            )
            contentsArray.put(
                JSONObject()
                    .put("role", "model")
                    .put("parts", JSONArray().put(JSONObject().put("text",
                        "Percebi! Tenho todos os dados do carro. Estou pronto para ajudar.")))
            )

            // Add conversation history
            for ((text, isUser) in history) {
                contentsArray.put(
                    JSONObject()
                        .put("role", if (isUser) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", text)))
                )
            }

            // Add new user message
            contentsArray.put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
            )

            val requestBody = JSONObject().put("contents", contentsArray).toString()

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
                .addHeader("Content-Type", "application/json")
                .post(requestBody.toRequestBody("application/json".toMediaTypeOrNull()))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext "Erro da API: ${response.code}"
                }
                val json = JSONObject(response.body?.string() ?: throw Exception("Empty"))
                json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            "Ocorreu um erro: ${e.localizedMessage}"
        }
    }

    /**
     * Cleans up markdown code blocks if the model outputs them anyway.
     */
    private fun cleanJsonResponse(rawText: String): String {
        var clean = rawText
        if (clean.startsWith("```json")) {
            clean = clean.substring(7)
        } else if (clean.startsWith("```")) {
            clean = clean.substring(3)
        }
        if (clean.endsWith("```")) {
            clean = clean.substring(0, clean.length - 3)
        }
        return clean.trim()
    }

    /**
     * Reads a Uri image, scales it down to max 1024px and JPEG-compresses it,
     * then returns a NO_WRAP Base64 string safe for Gemini inline data.
     */
    private fun uriToBase64(context: Context, uri: Uri): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val originalBytes = inputStream?.use { it.readBytes() } ?: return null

            // Decode → scale down → compress to JPEG
            val original = BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size)
                ?: return null

            val maxDim = 1024
            val scaled = if (original.width > maxDim || original.height > maxDim) {
                val ratio = maxDim.toFloat() / maxOf(original.width, original.height)
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * ratio).toInt(),
                    (original.height * ratio).toInt(),
                    true
                )
            } else original

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)

            // NO_WRAP = no newlines → Gemini accepts it correctly
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Returns the MIME type (always JPEG — we compress to JPEG before encoding).
     */
    private fun getMimeType(): String = "image/jpeg"
}
