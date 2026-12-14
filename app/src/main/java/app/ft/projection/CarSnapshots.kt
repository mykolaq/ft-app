package app.ft.projection

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.os.Environment
import android.provider.MediaStore
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

object CarSnapshots {
    private val current = MutableStateFlow<FrameGate?>(null)
    val source = current.asStateFlow()
    private class Request(val gate: FrameGate) {
        val result = CompletableDeferred<Frame>()
    }
    private class Frame(val width: Int, val height: Int, val pixels: ByteBuffer)
    private val pending = AtomicReference<Request?>()

    fun attach(gate: FrameGate) { current.value = gate }

    fun detach(gate: FrameGate) {
        current.compareAndSet(gate, null)
        val request = pending.get() ?: return
        if (request.gate === gate && pending.compareAndSet(request, null)) {
            request.result.completeExceptionally(IllegalStateException("Projection stopped"))
        }
    }

    suspend fun capture(gate: FrameGate): Bitmap = withContext(Dispatchers.Default) {
        val request = Request(gate)
        check(pending.compareAndSet(null, request))
        val frame = try {
            check(current.value === gate)
            gate.redraw()
            withTimeout(4000) { request.result.await() }
        } finally {
            pending.compareAndSet(request, null)
        }
        flipRows(frame.pixels, frame.width, frame.height)
        Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(false)
            copyPixelsFromBuffer(frame.pixels)
        }
    }

    // Only the EGL thread can read the back buffer, before eglSwapBuffers.
    fun readIfRequested(gate: FrameGate, width: Int, height: Int) {
        val request = pending.get() ?: return
        if (request.gate !== gate || !pending.compareAndSet(request, null)) return
        runCatching {
            require(width.toLong() * height in 1..8_388_608L)
            val pixels = ByteBuffer.allocateDirect(width * height * 4)
            GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
            Frame(width, height, pixels)
        }.fold(request.result::complete, request.result::completeExceptionally)
    }

    suspend fun save(context: Context, image: Bitmap) = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "FT-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/FT")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
        }
    }
}

// OpenGL rows start at the bottom. Keep the native RGBA byte order.
internal fun flipRows(pixels: ByteBuffer, width: Int, height: Int) {
    val stride = width * 4
    val first = ByteArray(stride)
    val last = ByteArray(stride)
    for (row in 0 until height / 2) {
        val top = row * stride
        val bottom = (height - 1 - row) * stride
        pixels.position(top)
        pixels.get(first)
        pixels.position(bottom)
        pixels.get(last)
        pixels.position(top)
        pixels.put(last)
        pixels.position(bottom)
        pixels.put(first)
    }
    pixels.rewind()
}
