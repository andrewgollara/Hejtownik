package pl.hejtownik.android.profileimages

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.hejtownik.android.newpost.PickedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

private const val MAX_SOURCE_PIXELS = 100_000_000L
private const val MAX_DECODED_PIXELS = 40_000_000L
private const val JPEG_QUALITY = 90

class BitmapProfileImageFitter(private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default) : ProfileImageFitter {

    override suspend fun fit(source: PickedImage, kind: ProfileImageKind, mode: FitMode): FitOutcome = withContext(ioDispatcher) {
        try {
            fitBlocking(source.bytes, kind, mode)
        } catch (e: IllegalArgumentException) {
            FitOutcome.Unreadable
        } catch (e: IOException) {
            FitOutcome.Unreadable
        } catch (e: OutOfMemoryError) {
            FitOutcome.Unreadable
        }
    }

    private fun fitBlocking(bytes: ByteArray, kind: ProfileImageKind, mode: FitMode): FitOutcome {
        if (bytes.isEmpty()) return FitOutcome.Unreadable
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return FitOutcome.Unreadable
        if (bounds.outWidth.toLong() * bounds.outHeight > MAX_SOURCE_PIXELS) return FitOutcome.Unreadable

        val orientation = orientationOf(bytes)
        val turned = orientation in 5..8
        val orientedWidth = if (turned) bounds.outHeight else bounds.outWidth
        val orientedHeight = if (turned) bounds.outWidth else bounds.outHeight

        val sample = sampleFor(orientedWidth, orientedHeight, kind)
        if ((orientedWidth / sample).toLong() * (orientedHeight / sample) > MAX_DECODED_PIXELS) return FitOutcome.Unreadable
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return FitOutcome.Unreadable
        val upright = upright(decoded, orientation)
        val plan = planFit(upright.width, upright.height, kind.targetWidth, kind.targetHeight, mode)
        val asPng = mode == FitMode.Whole || upright.hasAlpha()

        val canvasBitmap = Bitmap.createBitmap(plan.outWidth, plan.outHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        if (!asPng) canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(
            upright,
            Rect(plan.srcLeft, plan.srcTop, plan.srcLeft + plan.srcWidth, plan.srcTop + plan.srcHeight),
            Rect(plan.dstLeft, plan.dstTop, plan.dstLeft + plan.dstWidth, plan.dstTop + plan.dstHeight),
            paint,
        )

        val out = ByteArrayOutputStream()
        val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        if (!canvasBitmap.compress(format, JPEG_QUALITY, out)) return FitOutcome.Unreadable
        val extension = if (asPng) "png" else "jpg"
        val mime = if (asPng) "image/png" else "image/jpeg"
        return FitOutcome.Ok(FittedImage(out.toByteArray(), "${kind.name.lowercase()}.$extension", mime, plan.outWidth, plan.outHeight))
    }

    private fun sampleFor(width: Int, height: Int, kind: ProfileImageKind): Int {
        var sample = 1
        while (width / (sample * 2) >= kind.targetWidth && height / (sample * 2) >= kind.targetHeight) sample *= 2
        return sample
    }

    private fun orientationOf(bytes: ByteArray): Int =
        try {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (e: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        } catch (e: RuntimeException) {
            ExifInterface.ORIENTATION_NORMAL
        }

    private fun upright(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(-90f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
