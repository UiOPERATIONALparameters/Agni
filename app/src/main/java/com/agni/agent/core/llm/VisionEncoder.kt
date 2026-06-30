package com.agni.agent.core.llm

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Compresses a screenshot to a small JPEG and base64-encodes it as a data URI,
 * ready to send to an OpenAI-compatible /v1/chat/completions endpoint.
 *
 * Heuristic: resize longest edge to 1024 px, JPEG quality 70. This gives roughly
 * 100–200 KB per image (≈ 200–400 vision tokens on GPT-4o, less on Qwen-VL).
 */
object VisionEncoder {

    fun encodeScreenshot(
        bitmap: Bitmap,
        maxEdge: Int = 1024,
        quality: Int = 70,
    ): String {
        val scaled = scaleIfNeeded(bitmap, maxEdge)
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        val bytes = baos.toByteArray()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }

    fun encodeScreenshotFromPath(
        path: String,
        maxEdge: Int = 1024,
        quality: Int = 70,
    ): String? {
        val bm = BitmapFactory.decodeFile(path) ?: return null
        return encodeScreenshot(bm, maxEdge, quality).also { bm.recycle() }
    }

    private fun scaleIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = maxOf(w, h)
        if (longest <= maxEdge) return bitmap
        val scale = maxEdge.toFloat() / longest
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, nw, nh, true)
    }
}
