package com.contexivra.citizen.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

private const val MAX_SIDE = 768

/** Positions of the sampled frames, as fractions of the video length, evenly spread. */
fun samplePositions(count: Int): List<Float> = List(count) { (it + 0.5f) / count }

/** Opens a video once and extracts downscaled frames from it. Close it after use. */
class FrameSource(context: Context, uri: Uri) : AutoCloseable {
    private val retriever = MediaMetadataRetriever().apply { setDataSource(context, uri) }
    private val durationMs: Long =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

    suspend fun frameAt(position: Float): Bitmap? = withContext(Dispatchers.IO) {
        val frame = retriever.getFrameAtTime(
            (durationMs * position * 1000).toLong(),
            MediaMetadataRetriever.OPTION_CLOSEST,
        ) ?: return@withContext null
        val largest = max(frame.width, frame.height)
        val software = if (largest > MAX_SIDE) {
            val scale = MAX_SIDE.toFloat() / largest
            Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt(), (frame.height * scale).toInt(), true)
        } else {
            frame
        }
        // The on-device model needs a software bitmap.
        if (software.config == Bitmap.Config.HARDWARE) software.copy(Bitmap.Config.ARGB_8888, false) else software
    }

    override fun close() {
        retriever.release()
    }
}
