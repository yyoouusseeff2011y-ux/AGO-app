package com.example.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

data class AgoFilterPreset(
    val name: String,
    val matrixValues: FloatArray?
)

object AgoFilters {
    val all: List<AgoFilterPreset> = listOf(
        AgoFilterPreset("Original", null),
        AgoFilterPreset("Bright", floatArrayOf(
            1.15f, 0f, 0f, 0f, 18f,
            0f, 1.15f, 0f, 0f, 18f,
            0f, 0f, 1.15f, 0f, 18f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Warm Coffee", floatArrayOf(
            1.15f, 0.05f, 0f, 0f, 12f,
            0.03f, 1.02f, 0f, 0f, 5f,
            0f, 0f, 0.85f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Coffee Milk", floatArrayOf(
            1.08f, 0.06f, 0.02f, 0f, 20f,
            0.04f, 1.03f, 0.02f, 0f, 16f,
            0.02f, 0.04f, 0.92f, 0f, 10f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Dark Brown", floatArrayOf(
            0.92f, 0.08f, 0f, 0f, -15f,
            0.04f, 0.78f, 0f, 0f, -20f,
            0f, 0f, 0.62f, 0f, -25f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Cold", floatArrayOf(
            0.9f, 0f, 0f, 0f, -5f,
            0f, 1.0f, 0.05f, 0f, 4f,
            0f, 0.05f, 1.22f, 0f, 18f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Black & White", floatArrayOf(
            0.33f, 0.59f, 0.08f, 0f, 0f,
            0.33f, 0.59f, 0.08f, 0f, 0f,
            0.33f, 0.59f, 0.08f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Vintage", floatArrayOf(
            0.95f, 0.25f, 0.1f, 0f, 10f,
            0.1f, 0.88f, 0.1f, 0f, 5f,
            0.05f, 0.12f, 0.72f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Neon", floatArrayOf(
            1.45f, -0.15f, 0f, 0f, 5f,
            -0.1f, 1.35f, 0f, 0f, 10f,
            0f, -0.1f, 1.55f, 0f, 15f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Foggy", floatArrayOf(
            0.85f, 0.05f, 0.05f, 0f, 35f,
            0.05f, 0.85f, 0.05f, 0f, 35f,
            0.05f, 0.05f, 0.88f, 0f, 38f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Golden Hour", floatArrayOf(
            1.22f, 0.08f, 0f, 0f, 18f,
            0.05f, 1.08f, 0f, 0f, 8f,
            0f, 0f, 0.78f, 0f, -10f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Creamy", floatArrayOf(
            1.02f, 0.06f, 0.03f, 0f, 22f,
            0.03f, 1.00f, 0.03f, 0f, 20f,
            0.02f, 0.03f, 0.94f, 0f, 16f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Mocha", floatArrayOf(
            1.05f, 0.12f, 0f, 0f, -6f,
            0.06f, 0.92f, 0f, 0f, -10f,
            0f, 0.04f, 0.76f, 0f, -14f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Sepia", floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("Pastel", floatArrayOf(
            0.92f, 0.10f, 0.05f, 0f, 28f,
            0.05f, 0.92f, 0.08f, 0f, 26f,
            0.06f, 0.06f, 0.95f, 0f, 30f,
            0f, 0f, 0f, 1f, 0f
        )),
        AgoFilterPreset("High Contrast", floatArrayOf(
            1.35f, 0f, 0f, 0f, -35f,
            0f, 1.35f, 0f, 0f, -35f,
            0f, 0f, 1.35f, 0f, -35f,
            0f, 0f, 0f, 1f, 0f
        ))
    )

    fun colorFilterFor(name: String): ColorFilter? {
        val preset = all.firstOrNull { it.name == name } ?: return null
        val matrix = preset.matrixValues ?: return null
        return ColorFilter.colorMatrix(ComposeColorMatrix(matrix))
    }

    fun applyFilterToBitmap(source: Bitmap, filterName: String, rotationDegrees: Float = 0f): Bitmap {
        var working = source
        if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            working = Bitmap.createBitmap(working, 0, 0, working.width, working.height, matrix, true)
        }
        val preset = all.firstOrNull { it.name == filterName }?.matrixValues ?: return working
        val result = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(preset))
        }
        canvas.drawBitmap(working, 0f, 0f, paint)
        return result
    }
}

object MediaUtils {
    private const val CHUNK_CHAR_LIMIT = 450_000

    fun decodeBase64Bitmap(base64: String): Bitmap? {
        if (base64.isBlank()) return null
        return runCatching {
            val clean = base64.substringAfter("base64,", base64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    fun encodeBitmapToBase64(bitmap: Bitmap, maxDim: Int = 720, quality: Int = 72): String {
        val scaled = scaleBitmap(bitmap, maxDim)
        var currentQuality = quality
        var output: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, currentQuality, baos)
            output = baos.toByteArray()
            currentQuality -= 10
        } while (output.size > 480_000 && currentQuality >= 30)
        return Base64.encodeToString(output, Base64.NO_WRAP)
    }

    suspend fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDim: Int = 720,
        filterName: String = "Original",
        rotationDegrees: Float = 0f
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@runCatching null
            val filtered = AgoFilters.applyFilterToBitmap(rawBitmap, filterName, rotationDegrees)
            encodeBitmapToBase64(filtered, maxDim = maxDim)
        }.getOrNull()
    }

    suspend fun extractVideoThumbnailBase64(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val frame = retriever.getFrameAtTime(0)
            retriever.release()
            if (frame != null) encodeBitmapToBase64(frame, maxDim = 480, quality = 65) else ""
        }.getOrDefault("")
    }

    suspend fun getVideoDurationSeconds(context: Context, uri: Uri): Long = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            retriever.release()
            (ms / 1000L).coerceIn(0L, 60L)
        }.getOrDefault(0L)
    }

    suspend fun readUriToBase64Chunks(
        context: Context,
        uri: Uri,
        maxTotalBytes: Int = 5_000_000
    ): Pair<String, List<String>> = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext "" to emptyList()
        val capped = if (bytes.size > maxTotalBytes) bytes.copyOf(maxTotalBytes) else bytes
        val fullBase64 = Base64.encodeToString(capped, Base64.NO_WRAP)
        if (fullBase64.length <= CHUNK_CHAR_LIMIT) {
            fullBase64 to emptyList()
        } else {
            val chunks = fullBase64.chunked(CHUNK_CHAR_LIMIT)
            "" to chunks
        }
    }

    fun bytesToBase64Chunks(bytes: ByteArray): Pair<String, List<String>> {
        val fullBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return if (fullBase64.length <= CHUNK_CHAR_LIMIT) {
            fullBase64 to emptyList()
        } else {
            "" to fullBase64.chunked(CHUNK_CHAR_LIMIT)
        }
    }

    suspend fun writeBase64ToCacheFile(
        context: Context,
        base64: String,
        fileName: String
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val clean = base64.substringAfter("base64,", base64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            val file = File(context.cacheDir, fileName)
            FileOutputStream(file).use { it.write(bytes) }
            file
        }.getOrNull()
    }

    suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap, title: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$title.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AGO")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                true
            }.getOrDefault(false)
        }

    suspend fun saveVideoFileToGallery(context: Context, sourceFile: File, title: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "$title.mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AGO")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                true
            }.getOrDefault(false)
        }

    fun generateQrBitmap(content: String, sizePx: Int = 512, fgColor: Int = 0xFF4A2F1D.toInt(), bgColor: Int = 0xFFFFFFFF.toInt()): Bitmap {
        val writer = QRCodeWriter()
        val bitMatrix = writer.encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bitmap.setPixel(x, y, if (bitMatrix[x, y]) fgColor else bgColor)
            }
        }
        return bitmap
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        return runCatching {
            val scaled = scaleBitmap(bitmap, 720)
            val width = scaled.width
            val height = scaled.height
            val pixels = IntArray(width * height)
            scaled.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(binaryBitmap).text
        }.getOrNull()
    }

    private fun scaleBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height, 1f)
        if (ratio >= 1f) return bitmap
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
