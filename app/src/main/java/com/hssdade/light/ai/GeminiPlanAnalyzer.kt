package com.hssdade.light.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class PlanAnalysisResult(
    val outlets: Int,
    val switches: Int,
    val lights: Int,
    val circuits: Int,
    val panels: Int,
    val sqFt: Int,
    val confidence: String,
    val summaryEn: String,
    val summaryEs: String,
    val isFromAi: Boolean = true
)

object GeminiPlanAnalyzer {

    private const val WORKER_URL = "https://apexbid-plan-ai.juliojavier25-jjcl.workers.dev"
    private const val APP_SECRET = "ApexBid_2026_K9mP4vX7qR2wN8zL"

    suspend fun analyzePlanImage(imagePath: String, mode: String): Result<PlanAnalysisResult> =
        withContext(Dispatchers.IO) {
            try {
                val base64Image = encodeResizedJpegBase64(imagePath)
                    ?: return@withContext Result.failure(IllegalArgumentException("No se pudo leer la imagen"))

                val payload = JSONObject().apply {
                    put("imageBase64", base64Image)
                    put("mimeType", "image/jpeg")
                    put("mode", mode)
                }

                val conn = (URL(WORKER_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 45_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("X-App-Secret", APP_SECRET)
                }

                conn.outputStream.use { out ->
                    out.write(payload.toString().toByteArray(Charsets.UTF_8))
                }

                val code = conn.responseCode
                val responseStream = if (code in 200..299) conn.inputStream else conn.errorStream
                val responseBody = responseStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                conn.disconnect()

                if (code !in 200..299) {
                    return@withContext Result.failure(Exception("HTTP $code: $responseBody"))
                }

                val json = JSONObject(responseBody)
                val result = PlanAnalysisResult(
                    outlets = json.optInt("outlets", 0).coerceIn(0, 200),
                    switches = json.optInt("switches", 0).coerceIn(0, 150),
                    lights = json.optInt("lights", 0).coerceIn(0, 200),
                    circuits = json.optInt("circuits", 0).coerceIn(0, 60),
                    panels = json.optInt("panels", 0).coerceIn(0, 10),
                    sqFt = json.optInt("sqFt", 0).coerceIn(0, 50_000),
                    confidence = json.optString("confidence", "medium"),
                    summaryEn = json.optString("summaryEn", "AI blueprint scan completed"),
                    summaryEs = json.optString("summaryEs", "Análisis IA del plano completado"),
                    isFromAi = true
                )
                Result.success(result)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun encodeResizedJpegBase64(imagePath: String, maxDim: Int = 2048): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imagePath, bounds)
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        if (origW <= 0 || origH <= 0) return null

        var inSample = 1
        while (origW / inSample > maxDim * 2 || origH / inSample > maxDim * 2) {
            inSample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = inSample }
        val decoded = BitmapFactory.decodeFile(imagePath, decodeOpts) ?: return null

        val scale = maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
        val finalBmp = if (scale < 1f) {
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
            decoded.recycle()
            scaled
        } else {
            decoded
        }

        val baos = ByteArrayOutputStream()
        finalBmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
        finalBmp.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }
}
