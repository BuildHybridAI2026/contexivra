package com.contexivra.citizen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import kotlin.math.max

private const val MAX_SIDE = 1024

/** Decodes a picked photo as a software bitmap, downscaled so that inference stays fast. */
fun loadBitmap(context: Context, uri: Uri): Bitmap? = try {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val largest = max(info.size.width, info.size.height)
        if (largest > MAX_SIDE) {
            val scale = MAX_SIDE.toFloat() / largest
            decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
        }
    }
} catch (e: Exception) {
    null
}

/** The synthetic demo scene bundled with the app. Everything in it is fictional. */
fun demoBitmap(context: Context): Bitmap =
    BitmapFactory.decodeResource(context.resources, R.drawable.demo_scene)
