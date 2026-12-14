package app.ft.projection

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class CarSnapshotsTest {
    @Test
    fun rgbaRowsAreReversedWithoutChangingPixels() {
        for (height in 1..5) {
            val rows = List(height) { y -> ByteArray(12) { (y * 12 + it).toByte() } }
            val pixels = ByteBuffer.allocateDirect(12 * height)
            rows.forEach { pixels.put(it) }
            flipRows(pixels, 3, height)
            assertEquals(0, pixels.position())
            for (row in rows.reversed()) {
                val actual = ByteArray(12)
                pixels.get(actual)
                assertArrayEquals(row, actual)
            }
        }
    }
}
