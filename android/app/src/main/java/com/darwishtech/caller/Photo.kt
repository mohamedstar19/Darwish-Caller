package com.darwishtech.caller

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.max

private const val SIDE = 512

/**
 * A chosen picture as a small square JPEG, or null when it cannot be opened.
 * Writing it anew also drops what cameras add to a picture, such as where it was taken.
 */
fun readPhoto(context: Context, uri: Uri): ByteArray? = try {
    val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val scale = max(SIDE.toDouble() / info.size.width, SIDE.toDouble() / info.size.height)
        decoder.setTargetSize(ceil(info.size.width * scale).toInt(), ceil(info.size.height * scale).toInt())
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    val square = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    Canvas(square).apply {
        drawColor(Color.WHITE)
        // In tall pictures the face is above the middle.
        drawBitmap(picture, -(picture.width - SIDE) / 2f, -(picture.height - SIDE) / 3f, null)
    }
    ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}
