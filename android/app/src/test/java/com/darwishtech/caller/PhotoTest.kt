package com.darwishtech.caller

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoTest {
    private val app = ApplicationProvider.getApplicationContext<CallerApp>()
    private val file = File(app.cacheDir, "picked.jpg")

    /** Red above, blue below. */
    private fun picture(width: Int, height: Int) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        canvas.drawColor(Color.BLUE)
        canvas.drawRect(0f, 0f, width.toFloat(), height / 2f, Paint().apply { color = Color.RED })
        file.outputStream().use { out -> it.compress(Bitmap.CompressFormat.JPEG, 95, out) }
    }

    private fun read() = readPhoto(app, Uri.fromFile(file))!!

    private fun assertSquare(photo: Bitmap) = assertEquals(512 to 512, photo.width to photo.height)

    @Test fun `makes a small square of any picture`() {
        listOf(3000 to 1500, 900 to 2400, 100 to 60).forEach { (width, height) ->
            picture(width, height)
            val photo = read()
            assertSquare(BitmapFactory.decodeByteArray(photo, 0, photo.size))
            assertTrue("${photo.size} bytes", photo.size < 150_000)
        }
    }

    @Test fun `drops the place a picture was taken`() {
        picture(800, 800)
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "30/1,3/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(ExifInterface.TAG_MAKE, "SecretPhone")
            saveAttributes()
        }
        assertTrue(file.readText(Charsets.ISO_8859_1).contains("SecretPhone"))
        val photo = read().toString(Charsets.ISO_8859_1)
        assertFalse(photo.contains("SecretPhone"))
        assertFalse(photo.contains("Exif"))
    }

    @Test fun `the ringing copy is small, and pictures from strangers are measured first`() {
        val noise = Bitmap.createBitmap(1200, 1200, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(1)
        noise.setPixels(IntArray(1200 * 1200) { random.nextInt() or (0xFF shl 24) }, 0, 1200, 0, 0, 1200, 1200)
        file.outputStream().use { noise.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val small = callPhoto(read())!!
        assertEquals(256, decodePhoto(small)!!.width)
        assertTrue("${small.size} bytes: the server takes 64 KB", small.size < 65_536)
        assertNull("a small file can still unpack into a huge picture", decodePhoto(file.readBytes()))
        assertNull(decodePhoto(byteArrayOf(1, 2, 3)))
    }

    @Test fun `turns away what is not a picture`() {
        file.writeText("not a picture")
        assertNull(readPhoto(app, Uri.fromFile(file)))
        assertNull(readPhoto(app, Uri.fromFile(File(app.cacheDir, "missing.jpg"))))
    }

    @Test fun `is part of the contact file in short lines`() {
        val bytes = ByteArray(1000) { it.toByte() }
        val contact = vCard("أحمد", emptyMap(), bytes)
        val lines = contact.split("\r\n")
        val start = lines.indexOfFirst { it.startsWith("PHOTO;ENCODING=b;TYPE=JPEG:") }
        val folded = lines.drop(start + 1).takeWhile { it.startsWith(" ") }
        assertTrue(lines.drop(start).all { it.length <= 75 })
        val text = lines[start].substringAfter(':') + folded.joinToString("") { it.drop(1) }
        assertTrue(bytes.contentEquals(java.util.Base64.getDecoder().decode(text)))
        assertEquals("END:VCARD", lines[start + 1 + folded.size])
    }
}
