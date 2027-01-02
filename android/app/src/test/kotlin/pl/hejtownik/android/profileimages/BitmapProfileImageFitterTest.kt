package pl.hejtownik.android.profileimages

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.newpost.PickedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class)
class BitmapProfileImageFitterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val fitter = BitmapProfileImageFitter()

    private fun encode(width: Int, height: Int, color: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return ByteArrayOutputStream().also { bitmap.compress(format, 95, it) }.toByteArray()
    }

    private fun picked(bytes: ByteArray, mime: String) = PickedImage(bytes, "IMG_0001.jpg", mime)

    private fun decode(bytes: ByteArray): Bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))

    private suspend fun fitOk(source: PickedImage, kind: ProfileImageKind, mode: FitMode): FittedImage =
        assertIs<FitOutcome.Ok>(fitter.fit(source, kind, mode)).image

    @Test
    fun aCroppedPhotoIsAJpegOfTheTargetShapeNamedAfterTheKind() = runTest {
        val source = picked(encode(800, 600, Color.RED, Bitmap.CompressFormat.JPEG), "image/jpeg")

        val image = fitOk(source, ProfileImageKind.Avatar, FitMode.Crop)

        assertEquals("image/jpeg", image.mime)
        assertEquals("avatar.jpg", image.filename)
        assertEquals(512, image.width)
        assertEquals(512, image.height)
        val decoded = decode(image.bytes)
        assertEquals(512, decoded.width)
        assertEquals(512, decoded.height)
    }

    @Test
    fun theBannerIsThreeTimesAsWideAsHigh() = runTest {
        val source = picked(encode(3000, 2000, Color.BLUE, Bitmap.CompressFormat.JPEG), "image/jpeg")

        val image = fitOk(source, ProfileImageKind.Banner, FitMode.Crop)

        assertEquals(1500, image.width)
        assertEquals(500, image.height)
        assertEquals("banner.jpg", image.filename)
    }

    @Test
    fun aSmallPictureIsNotBlownUp() = runTest {
        val source = picked(encode(100, 60, Color.GREEN, Bitmap.CompressFormat.PNG), "image/png")

        val image = fitOk(source, ProfileImageKind.Avatar, FitMode.Crop)

        assertEquals(60, image.width)
        assertEquals(60, image.height)
    }

    @Test
    fun fittingWholeKeepsTheWholePictureOnATransparentCanvas() = runTest {
        val source = picked(encode(200, 200, Color.RED, Bitmap.CompressFormat.PNG), "image/png")

        val image = fitOk(source, ProfileImageKind.Userbar, FitMode.Whole)

        assertEquals("image/png", image.mime)
        assertEquals("userbar.png", image.filename)
        val decoded = decode(image.bytes)
        assertEquals(1000, decoded.width)
        assertEquals(200, decoded.height)
        assertEquals(0, Color.alpha(decoded.getPixel(2, 100)))
        assertEquals(Color.RED, decoded.getPixel(500, 100))
    }

    @Test
    fun theRotationTheCameraRecordedIsAppliedAndTheLocationIsGone() = runTest {
        val file = folder.newFile("photo.jpg")
        file.writeBytes(encode(400, 200, Color.YELLOW, Bitmap.CompressFormat.JPEG))
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "52/1,13/1,30/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "21/1,0/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            setAttribute(ExifInterface.TAG_MAKE, "Acme")
            saveAttributes()
        }
        val bytes = file.readBytes()
        assertTrue(ExifInterface(ByteArrayInputStream(bytes)).getAttribute(ExifInterface.TAG_GPS_LATITUDE) != null, "the test photo has a location")

        val image = fitOk(picked(bytes, "image/jpeg"), ProfileImageKind.Userbar, FitMode.Whole)
        val crop = fitOk(picked(bytes, "image/jpeg"), ProfileImageKind.Avatar, FitMode.Crop)

        for (output in listOf(image, crop)) {
            val exif = ExifInterface(ByteArrayInputStream(output.bytes))
            assertEquals(null, exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
            assertEquals(null, exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
            assertEquals(null, exif.getAttribute(ExifInterface.TAG_MAKE))
            assertFalse(String(output.bytes, Charsets.ISO_8859_1).contains("Acme"))
        }
        assertEquals(200, crop.width)
        assertEquals(200, crop.height)
        val whole = decode(image.bytes)
        assertEquals(200, whole.height)
    }

    @Test
    fun somethingThatIsNotAPictureIsUnreadable() = runTest {
        assertEquals(FitOutcome.Unreadable, fitter.fit(picked(ByteArray(64) { 7 }, "image/jpeg"), ProfileImageKind.Avatar, FitMode.Crop))
        assertEquals(FitOutcome.Unreadable, fitter.fit(picked(ByteArray(0), "image/png"), ProfileImageKind.Avatar, FitMode.Crop))
    }

    private fun flatGrayPng(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        fun chunk(type: String, data: ByteArray) {
            val crc = java.util.zip.CRC32().apply { update(type.toByteArray(Charsets.US_ASCII)); update(data) }
            out.write(java.nio.ByteBuffer.allocate(4).putInt(data.size).array())
            out.write(type.toByteArray(Charsets.US_ASCII))
            out.write(data)
            out.write(java.nio.ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
        }
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk("IHDR", java.nio.ByteBuffer.allocate(13).putInt(width).putInt(height).put(8).put(0).put(0).put(0).put(0).array())
        val packed = ByteArrayOutputStream()
        val deflater = java.util.zip.DeflaterOutputStream(packed)
        val row = ByteArray(width + 1)
        repeat(height) { deflater.write(row) }
        deflater.finish()
        chunk("IDAT", packed.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    @Test
    fun aVeryWidePictureThatWouldNeedHugeMemoryIsRefusedBeforeItIsDecoded() = runTest {
        val source = picked(flatGrayPng(width = 60000, height = 1000), "image/png")
        assertEquals(FitOutcome.Unreadable, fitter.fit(source, ProfileImageKind.Avatar, FitMode.Crop))
    }
}
