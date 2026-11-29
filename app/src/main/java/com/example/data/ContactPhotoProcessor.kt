package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Off-main-thread contact photo decoding, downsampling, cropping, and JPEG compression.
 *
 * - Reads URI streams and bounds on [Dispatchers.IO].
 * - Computes downsampling ratios, renders crops, and compresses JPEG output on [Dispatchers.Default].
 * - Bounds decoded source bitmaps so full-resolution camera photos do not exhaust heap memory.
 * - Safely recycles intermediate bitmaps without touching active UI preview bitmaps.
 */
object ContactPhotoProcessor {

    const val DEFAULT_MAX_SOURCE_DIMENSION_PX = 1024
    const val DEFAULT_PREVIEW_MAX_DIMENSION_PX = 512
    const val DEFAULT_CROP_OUTPUT_SIZE_PX = 320
    const val DEFAULT_JPEG_QUALITY = 90

    data class CroppedContactPhoto(
        val previewBitmap: Bitmap,
        val jpegBytes: ByteArray
    )

    /**
     * Decodes a contact photo from [uri] off the main thread using a two-pass bounds + `inSampleSize`
     * strategy so unnecessarily large source images are never loaded at full resolution.
     */
    suspend fun decodeSampledBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = DEFAULT_MAX_SOURCE_DIMENSION_PX,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        computeDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): Bitmap? {
        val appContext = context.applicationContext
        val boundedMax = maxDimensionPx.coerceAtLeast(64)

        val bounds = withContext(ioDispatcher) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
                opts
            }.getOrNull()
        }

        val sampleSize = withContext(computeDispatcher) {
            if (bounds != null && bounds.outWidth > 0 && bounds.outHeight > 0) {
                calculateInSampleSize(bounds.outWidth, bounds.outHeight, boundedMax, boundedMax)
            } else {
                1
            }
        }

        val decoded = withContext(ioDispatcher) {
            runCatching {
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                }
            }.getOrNull()
        } ?: return null

        return withContext(computeDispatcher) {
            scaleDownIfExceeds(decoded, boundedMax)
        }
    }

    /**
     * Decodes persisted contact photo bytes into a bounded preview [Bitmap] off the main thread.
     */
    suspend fun decodePreviewBitmapFromBytes(
        bytes: ByteArray?,
        maxDimensionPx: Int = DEFAULT_PREVIEW_MAX_DIMENSION_PX,
        computeDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        val boundedMax = maxDimensionPx.coerceAtLeast(64)
        return withContext(computeDispatcher) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val sampleSize = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    calculateInSampleSize(bounds.outWidth, bounds.outHeight, boundedMax, boundedMax)
                } else {
                    1
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                    ?: return@runCatching null
                scaleDownIfExceeds(decoded, boundedMax)
            }.getOrNull()
        }
    }

    /**
     * Renders the user's pan/zoom crop and compresses it to JPEG bytes on [computeDispatcher].
     */
    suspend fun cropAndCompressContactPhoto(
        source: Bitmap,
        zoom: Float,
        panX: Float,
        panY: Float,
        outputSize: Int = DEFAULT_CROP_OUTPUT_SIZE_PX,
        jpegQuality: Int = DEFAULT_JPEG_QUALITY,
        computeDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): CroppedContactPhoto = withContext(computeDispatcher) {
        val safeOutputSize = outputSize.coerceIn(64, 1024)
        val safeQuality = jpegQuality.coerceIn(50, 100)
        val cropped = renderCroppedContactBitmap(
            source = source,
            zoom = zoom,
            panX = panX,
            panY = panY,
            outputSize = safeOutputSize
        )
        val out = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.JPEG, safeQuality, out)
        CroppedContactPhoto(
            previewBitmap = cropped,
            jpegBytes = out.toByteArray()
        )
    }

    internal fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while (
                halfHeight / inSampleSize >= reqHeight &&
                halfWidth / inSampleSize >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun scaleDownIfExceeds(bitmap: Bitmap, maxDimensionPx: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDimensionPx) return bitmap
        val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val scaled = try {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } catch (_: Throwable) {
            return bitmap
        }
        if (scaled !== bitmap) {
            safeRecycle(bitmap)
        }
        return scaled
    }

    internal fun renderCroppedContactBitmap(
        source: Bitmap,
        zoom: Float,
        panX: Float,
        panY: Float,
        outputSize: Int
    ): Bitmap {
        val result = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val srcW = source.width.toFloat().coerceAtLeast(1f)
        val srcH = source.height.toFloat().coerceAtLeast(1f)
        val baseScale = max(outputSize / srcW, outputSize / srcH) * zoom

        val scaledW = srcW * baseScale
        val scaledH = srcH * baseScale
        val translateX = (outputSize - scaledW) / 2f + (panX / 200f) * outputSize
        val translateY = (outputSize - scaledH) / 2f + (panY / 200f) * outputSize

        val matrix = Matrix().apply {
            postScale(baseScale, baseScale)
            postTranslate(translateX, translateY)
        }
        canvas.drawBitmap(source, matrix, paint)
        return result
    }

    fun safeRecycle(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) {
            try {
                bitmap.recycle()
            } catch (_: Throwable) {
            }
        }
    }
}
