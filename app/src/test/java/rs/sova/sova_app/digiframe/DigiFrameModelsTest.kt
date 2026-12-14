package rs.sova.sova_app.digiframe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class DigiFrameModelsTest {

    @Test
    fun fontAcceptsWhatTheFrameCanDraw() {
        assertTrue(unsupportedChars("Hello Sova! 12:30 -5%").isEmpty())
        assertEquals(setOf('П', 'Р', 'И', 'В', 'Е', 'Т'), unsupportedChars("Привет"))
        assertEquals(setOf(','), unsupportedChars("hi, you"))
    }

    @Test
    fun onlineMeansReportedInTheLastThreeMinutes() {
        val now = 1_000_000_000L
        assertFalse(isOnline(null, now))
        assertFalse(isOnline(FrameStatus(lastSeen = null), now))
        assertTrue(isOnline(FrameStatus(lastSeen = Date(now - 60_000)), now))
        assertFalse(isOnline(FrameStatus(lastSeen = Date(now - ONLINE_WINDOW_MS - 1)), now))
    }

    @Test
    fun pendingUntilTheFrameAcknowledgesTheSeq() {
        assertFalse(isPending(null, null))
        assertTrue(isPending(FrameControl(seq = 3), null))
        assertTrue(isPending(FrameControl(seq = 3), FrameStatus(ackSeq = 2)))
        assertFalse(isPending(FrameControl(seq = 3), FrameStatus(ackSeq = 3)))
    }

    @Test
    fun changingBrightnessKeepsWhatTheFrameShowsNow() {
        // The app last asked for the clock, then Telegram switched the frame to weather.
        val control = FrameControl(mode = FrameMode.Clock.id, message = "OLD", brightness = BRIGHTNESS_AUTO, seq = 5)
        val status = FrameStatus(mode = FrameMode.Weather.id, message = "OLD", ackSeq = 5)
        val next = nextControl(control, status, brightness = 40)
        assertEquals(FrameMode.Weather.id, next.mode)
        assertEquals(40, next.brightness)
    }

    @Test
    fun whileACommandIsPendingTheNextOneBuildsOnIt() {
        val control = FrameControl(mode = FrameMode.Message.id, message = "HI", brightness = 30, seq = 6)
        val status = FrameStatus(mode = FrameMode.Clock.id, ackSeq = 5)
        val next = nextControl(control, status, brightness = 60)
        assertEquals(FrameMode.Message.id, next.mode)
        assertEquals("HI", next.message)
        assertEquals(60, next.brightness)
    }

    @Test
    fun scheduleResetOnTheFrameIsNotUndoneByTheApp() {
        // We set 50 %, then at 21:00 the frame cleared it back to 100 % (auto).
        val control = FrameControl(mode = FrameMode.Clock.id, brightness = 50, seq = 7)
        val status = FrameStatus(mode = FrameMode.Clock.id, brightness = 100, ackSeq = 7)
        assertEquals(BRIGHTNESS_AUTO, effectiveBrightness(control, status))
        val next = nextControl(control, status, mode = FrameMode.Weather.id)
        assertEquals(BRIGHTNESS_AUTO, next.brightness)
        // A Telegram /brightness 30 is kept too.
        assertEquals(30, effectiveBrightness(control, status.copy(brightness = 30)))
    }

    @Test
    fun messagesAreCutToWhatTheFrameShows() {
        val next = nextControl(null, null, mode = FrameMode.Message.id, message = "x".repeat(100))
        assertEquals(MESSAGE_MAX, next.message.length)
    }
}
