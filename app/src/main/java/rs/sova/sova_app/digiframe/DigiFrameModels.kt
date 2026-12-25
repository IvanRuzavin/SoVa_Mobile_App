package rs.sova.sova_app.digiframe

import java.util.Date

/**
 * SoVa DigiFrame: the 64×64 LED clock (Renesas EK-RA8D2, Zephyr).
 *
 * The app and the frame talk through two Firestore documents:
 *   digiframe/control  written by the app:   { mode, message, picture, brightness, seq, updatedAt, by }
 *   digiframe/status   written by the frame: { mode, message, picture, brightness, ackSeq, lastSeen, ... }
 * The frame polls `control` every few seconds over Wi-Fi and applies it when `seq` changes,
 * then reports what it shows in `status` (ackSeq = the seq it applied).
 */
enum class FrameMode(val id: Int, val label: String, val emoji: String) {
    Clock(0, "Часы", "🕐"),
    Weather(1, "Погода", "⛅"),
    Air(2, "Воздух", "🌫️"),
    Message(3, "Сообщение", "💬"),
    Celebration(4, "Праздник", "🎉"),
    Picture(5, "Картинка", "🖼️"),
    Geometry(6, "Тест панелей", "🧩");

    companion object {
        fun of(id: Int?): FrameMode? = entries.firstOrNull { it.id == id }
    }
}

/** The pictures of [FrameMode.Picture]; the id is what the frame understands (firmware df64_picture_t). */
enum class FramePicture(val id: Int, val label: String, val emoji: String) {
    Heart(0, "Сердце", "❤️"),
    Owls(1, "Совушки", "🦉"),
    Flowers(2, "Цветы", "🌷"),
    Rainbow(3, "Радуга", "🌈"),
    Stars(4, "Звёзды", "✨");

    companion object {
        fun of(id: Int?): FramePicture? = entries.firstOrNull { it.id == id }
    }
}

/** What the app asked for. brightness = -1 means "auto" (the frame's day/night levels). */
data class FrameControl(
    val mode: Int = FrameMode.Clock.id,
    val message: String = "",
    val picture: Int = FramePicture.Heart.id,
    val brightness: Int = BRIGHTNESS_AUTO,
    val seq: Long = 0,
)

/** What the frame reports it is showing. */
data class FrameStatus(
    val mode: Int = FrameMode.Clock.id,
    val message: String = "",
    val picture: Int = FramePicture.Heart.id,
    val brightness: Int = 100,
    val ackSeq: Long = -1,
    val lastSeen: Date? = null,
    val safePacing: Boolean = false,
    val firmware: String = "",
)

const val BRIGHTNESS_AUTO = -1
const val MESSAGE_MAX = 64

/** The frame reports every minute; allow for a missed report or two. */
const val ONLINE_WINDOW_MS = 3 * 60 * 1000L

/** Characters the frame's 5×7 font can draw (it upper-cases letters itself). */
private const val FONT_CHARS = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ!?:.,'\"()-/%+*=" +
    "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ" +
    "«»“”„‘’–—…" // typed by phone keyboards; the frame draws them as " ' - ...

/** Characters of [text] the frame cannot draw (it shows them as blanks or '?'). */
fun unsupportedChars(text: String): Set<Char> =
    text.uppercase().filterNot { it in FONT_CHARS }.toSet()

fun isOnline(status: FrameStatus?, now: Long = System.currentTimeMillis()): Boolean {
    val seen = status?.lastSeen ?: return false
    return now - seen.time in 0..ONLINE_WINDOW_MS
}

/** True while the frame has not yet applied the last command. */
fun isPending(control: FrameControl?, status: FrameStatus?): Boolean =
    control != null && control.seq > 0 && (status == null || status.ackSeq < control.seq)

/**
 * The brightness the frame is really on. The frame clears a manual brightness by itself
 * at 21:00 and 07:00, and Telegram can change it too, so the reported status wins unless
 * our last command is still waiting. 100 % on the frame is the same as auto.
 */
fun effectiveBrightness(control: FrameControl?, status: FrameStatus?): Int = when {
    status != null && !isPending(control, status) ->
        if (status.brightness >= 100) BRIGHTNESS_AUTO else status.brightness
    else -> control?.brightness ?: BRIGHTNESS_AUTO
}

/**
 * The full state to send for one change. It starts from what the frame actually shows
 * (a Telegram command may have changed it), so changing only the brightness does not
 * bring back an old screen from the last app command.
 */
fun nextControl(
    control: FrameControl?,
    status: FrameStatus?,
    mode: Int? = null,
    message: String? = null,
    brightness: Int? = null,
    picture: Int? = null,
): FrameControl {
    val base = when {
        status != null && !isPending(control, status) ->
            FrameControl(
                mode = status.mode,
                message = status.message,
                picture = status.picture,
                brightness = effectiveBrightness(control, status),
                seq = control?.seq ?: 0,
            )
        control != null -> control
        else -> FrameControl()
    }
    return base.copy(
        mode = mode ?: base.mode,
        message = (message ?: base.message).take(MESSAGE_MAX),
        picture = picture ?: base.picture,
        brightness = brightness ?: base.brightness,
    )
}
