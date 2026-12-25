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
        assertTrue(unsupportedChars("Don't forget, (milk)").isEmpty())
        assertTrue(unsupportedChars("Привет, Сова!").isEmpty())
        assertTrue(unsupportedChars("абвгдеёжзийклмнопрстуфхцчшщъыьэюя").isEmpty())
        assertTrue(unsupportedChars("«Люблю» — “да”…").isEmpty())
        assertEquals(setOf('Ђ'), unsupportedChars("ђ"))
        assertEquals(setOf(';'), unsupportedChars("hi; you"))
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
    fun pictureIdsMatchTheFirmware() {
        // firmware/include/digiframe64.h: DF64_PICTURE = 5, df64_picture_t 0..4
        assertEquals(5, FrameMode.Picture.id)
        assertEquals(listOf(0, 1, 2, 3, 4), FramePicture.entries.map { it.id })
        assertEquals(FramePicture.Rainbow, FramePicture.of(3))
        assertEquals(null, FramePicture.of(9))
    }

    @Test
    fun choosingAPictureSwitchesToPictureModeAndKeepsTheRest() {
        val control = FrameControl(mode = FrameMode.Clock.id, message = "HI", brightness = 40, seq = 8)
        val status = FrameStatus(mode = FrameMode.Clock.id, message = "HI", brightness = 40, ackSeq = 8)
        val next = nextControl(control, status, mode = FrameMode.Picture.id, picture = FramePicture.Owls.id)
        assertEquals(FrameMode.Picture.id, next.mode)
        assertEquals(FramePicture.Owls.id, next.picture)
        assertEquals("HI", next.message)
        assertEquals(40, next.brightness)
    }

    @Test
    fun aPictureChosenInTelegramIsKept() {
        // The frame shows the rainbow (Telegram /picture rainbow); the app only changes the brightness.
        val control = FrameControl(mode = FrameMode.Picture.id, picture = FramePicture.Heart.id, seq = 9)
        val status = FrameStatus(mode = FrameMode.Picture.id, picture = FramePicture.Rainbow.id, ackSeq = 9)
        val next = nextControl(control, status, brightness = 70)
        assertEquals(FramePicture.Rainbow.id, next.picture)
        assertEquals(FrameMode.Picture.id, next.mode)
    }

    @Test
    fun messagesAreCutToWhatTheFrameShows() {
        val next = nextControl(null, null, mode = FrameMode.Message.id, message = "x".repeat(100))
        assertEquals(MESSAGE_MAX, next.message.length)
    }
}
