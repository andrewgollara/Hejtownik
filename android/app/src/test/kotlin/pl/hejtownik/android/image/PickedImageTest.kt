package pl.hejtownik.android.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PickedImageModelTest {

    @Test
    fun contentAddressesFromThePickerAreAccepted() {
        assertTrue(isPickedImageModel("content://media/picker/0/com.android.providers.media.photopicker/media/1000000123"))
        assertTrue(isPickedImageModel("content://com.android.providers.media.documents/document/image%3A42"))
        assertTrue(isPickedImageModel("CONTENT://media/picker/1"))
    }

    @Test
    fun everythingElseIsRefused() {
        for (model in listOf(
            "file:///data/data/pl.hejtownik.app/files/datastore/hejtownik_secrets.preferences_pb",
            "https://cdn.hejto.pl/a.jpg",
            "http://example.com/a.jpg",
            "android.resource://pl.hejtownik.app/1234",
            "/sdcard/a.jpg",
            "a.jpg",
            "",
            "   ",
            "content://",
            " content://media/picker/1",
            "content://media/picker/1" + Char(0),
        )) {
            assertFalse(isPickedImageModel(model), model)
        }
        assertFalse(isPickedImageModel(null))
        assertFalse(isPickedImageModel(42))
    }
}

class UploadFilenameTest {

    @Test
    fun aSaneNameIsKept() {
        assertEquals("IMG_2024.jpg", uploadFilename("IMG_2024.jpg", "image/jpeg", 1))
        assertEquals("zdjęcie z wakacji.png", uploadFilename("zdjęcie z wakacji.png", "image/png", 1))
    }

    @Test
    fun directoriesAreDroppedWhateverTheSeparator() {
        assertEquals("c.png", uploadFilename("a/b/../c.png", "image/png", 1))
        assertEquals("c.png", uploadFilename("a\\b\\c.png", "image/png", 1))
    }

    @Test
    fun aMissingOrBlankNameIsMadeFromTheNumberAndTheKindOfPicture() {
        assertEquals("zdjecie-2.jpg", uploadFilename(null, "image/jpeg", 2))
        assertEquals("zdjecie-3.png", uploadFilename("  ", "image/png", 3))
        assertEquals("zdjecie-1.webp", uploadFilename("", "image/webp", 1))
        assertEquals("zdjecie-4.heic", uploadFilename(null, "image/heic", 4))
    }

    @Test
    fun aNameWithNoExtensionGetsTheOneOfItsKind() {
        assertEquals("foto.jpg", uploadFilename("foto", "image/jpeg", 1))
        assertEquals("foto.gif", uploadFilename("foto", "image/gif", 1))
    }

    @Test
    fun anUnknownKindOfPictureGetsNoGuessedExtension() {
        assertEquals("zdjecie-1", uploadFilename(null, "image/x-weird", 1))
    }

    @Test
    fun controlCharactersAreDroppedAndALongNameIsCutKeepingItsExtension() {
        assertEquals("ab.jpg", uploadFilename("a" + Char(7) + "b" + Char(10) + ".jpg", "image/jpeg", 1))
        val long = uploadFilename("x".repeat(500) + ".jpg", "image/jpeg", 1)
        assertTrue(long.length <= 100, "${long.length}")
        assertTrue(long.endsWith(".jpg"))
    }
}
