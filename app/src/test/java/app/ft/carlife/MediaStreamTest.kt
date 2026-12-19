package app.ft.carlife

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaStreamTest {
    @Test fun onlyAStalledStreamIsRestartedOnTrackChange() {
        val packets = mutableListOf<Int>()
        var time = 0L
        var delay = 0L
        val media = MediaStream({ id, _ ->
            packets += id
            if (id == CarLifeProtocol.MEDIA_DATA) time += delay
        }, { _, _ -> }, { time })
        media.oldVehicle = false
        val pcm = ByteArray(4)
        media.data(pcm)
        packets.clear()
        media.trackChanged()
        delay = 5105
        media.data(pcm)
        assertEquals(listOf(CarLifeProtocol.MEDIA_DATA), packets)
        packets.clear()
        delay = 0
        media.data(pcm)
        media.trackChanged()
        media.data(pcm)
        media.trackChanged()
        media.data(pcm)
        assertEquals(listOf(CarLifeProtocol.MEDIA_DATA, CarLifeProtocol.MEDIA_STOP, CarLifeProtocol.MEDIA_INIT,
            CarLifeProtocol.MEDIA_DATA, CarLifeProtocol.MEDIA_DATA), packets)
    }

    private val out = ArrayList<String>()
    private var now = 10_000L
    private val stream = MediaStream(
        send = { id, _ -> out += CarLifeProtocol.name(id) },
        status = { module, state -> out += "status $module:$state" },
        clock = { now }
    )

    @Test
    fun soundOpensTheStreamTheWayBaiduDoesForOlderCars() {
        stream.data(ByteArray(4))
        stream.data(ByteArray(4))
        assertEquals(listOf("MEDIA_INIT", "MEDIA_STOP", "MEDIA_INIT", "status 3:1", "MEDIA_DATA", "MEDIA_DATA"), out)
    }

    @Test
    fun newerCarsGetASingleInit() {
        stream.oldVehicle = false
        stream.data(ByteArray(4))
        assertEquals(listOf("MEDIA_INIT", "status 3:1", "MEDIA_DATA"), out)
    }

    @Test
    fun quietForThreeQuartersOfASecondPausesTheMusic() {
        stream.data(ByteArray(4))
        out.clear()
        now += 700
        assertFalse(stream.idle())
        now += 60
        assertTrue(stream.idle())
        assertEquals(listOf("MEDIA_PAUSE", "status 3:0"), out)
        assertFalse(stream.open)
        out.clear()
        stream.data(ByteArray(4))
        assertEquals(listOf("MEDIA_INIT", "MEDIA_STOP", "MEDIA_INIT", "status 3:1", "MEDIA_DATA"), out)
    }

    @Test
    fun comingBackToCarLifeStartsTheStreamAfreshAtMostOnceInFiveSeconds() {
        stream.data(ByteArray(4))
        out.clear()
        stream.launchedAgain()
        stream.data(ByteArray(4))
        assertEquals(listOf("MEDIA_PAUSE", "status 3:0", "MEDIA_INIT", "MEDIA_STOP", "MEDIA_INIT", "status 3:1", "MEDIA_DATA"), out)
        out.clear()
        now += 2000
        stream.launchedAgain()
        stream.data(ByteArray(4))
        assertEquals(listOf("MEDIA_DATA"), out)
        out.clear()
        now += 6000
        stream.launchedAgain()
        assertTrue(stream.idle())
        assertEquals(listOf("MEDIA_PAUSE", "status 3:0"), out)
    }

    @Test
    fun nothingIsSentForSilenceThatNeverStarted() {
        assertFalse(stream.idle())
        stream.launchedAgain()
        assertFalse(stream.idle())
        stream.data(ByteArray(0))
        assertTrue(out.isEmpty())
    }

    @Test
    fun forgettingStartsOverWithInit() {
        stream.data(ByteArray(4))
        stream.forget()
        out.clear()
        stream.data(ByteArray(4))
        assertEquals("MEDIA_INIT", out.first())
        assertEquals(2, stream.opened)
    }
}
