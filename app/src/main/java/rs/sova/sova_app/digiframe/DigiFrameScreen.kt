package rs.sova.sova_app.digiframe

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import rs.sova.sova_app.ui.SectionCard
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun DigiFrameScreen(modifier: Modifier = Modifier, viewModel: DigiFrameViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val sendError by viewModel.sendError.collectAsState()

    if (state.loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusCard(state)
        state.error?.let { ErrorText("Нет доступа к рамке: $it") }
        sendError?.let { ErrorText(it) }
        ModeCard(current = state.status?.mode ?: state.control?.mode, onMode = viewModel::setMode)
        PictureCard(
            current = (state.status?.picture ?: state.control?.picture)
                .takeIf { (state.status?.mode ?: state.control?.mode) == FrameMode.Picture.id },
            onPicture = viewModel::showPicture,
        )
        MessageCard(initial = state.control?.message.orEmpty(), onShow = viewModel::showMessage)
        BrightnessCard(state, onAuto = viewModel::setAutoBrightness, onPercent = viewModel::setBrightness)
        Text(
            "Рамка проверяет команды по Wi-Fi каждые несколько секунд, поэтому изменения " +
                "появляются через 3–10 секунд. Telegram-бот рамки тоже продолжает работать.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatusCard(state: DigiFrameUiState) {
    val status = state.status
    SectionCard("SoVa DigiFrame 🦉") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(if (state.online) Color(0xFF3FB950) else Color(0xFF8B949E)),
            )
            val seen = status?.lastSeen?.let { SimpleDateFormat("HH:mm, d MMM", Locale.forLanguageTag("ru")).format(it) }
            Text(
                when {
                    state.online -> "  В сети"
                    seen != null -> "  Не в сети · последний раз $seen"
                    else -> "  Рамка ещё не подключалась"
                },
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (status != null) {
            val mode = FrameMode.of(status.mode)
            Text("Сейчас: ${mode?.emoji.orEmpty()} ${mode?.label ?: "—"} · яркость ${status.brightness}%")
            if (status.mode == FrameMode.Message.id && status.message.isNotBlank()) {
                Text("«${status.message}»", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (status.mode == FrameMode.Picture.id) {
                FramePicture.of(status.picture)?.let {
                    Text("${it.emoji} ${it.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        when {
            state.pending -> Text("⏳ Команда отправлена, ждём рамку…", color = MaterialTheme.colorScheme.primary)
            state.control != null && status != null -> Text("✓ Рамка показывает последнюю команду")
        }
        if (status?.safePacing == true) {
            Text(
                "Рамка перешла на медленный режим SPI (матрица не успевала). Экран обновляется дольше.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModeCard(current: Int?, onMode: (FrameMode) -> Unit) {
    SectionCard("Экран") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FrameMode.entries.forEach { mode ->
                FilterChip(
                    selected = current == mode.id,
                    onClick = { onMode(mode) },
                    label = { Text("${mode.emoji} ${mode.label}") },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PictureCard(current: Int?, onPicture: (FramePicture) -> Unit) {
    SectionCard("Картинка") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FramePicture.entries.forEach { picture ->
                FilterChip(
                    selected = current == picture.id,
                    onClick = { onPicture(picture) },
                    label = { Text("${picture.emoji} ${picture.label}") },
                )
            }
        }
        Text(
            "Анимированная картинка на весь экран: сердце бьётся, совушки моргают, звёзды мерцают.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MessageCard(initial: String, onShow: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(initial) { if (text.isEmpty()) text = initial }
    val bad = unsupportedChars(text)
    SectionCard("Сообщение") {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(MESSAGE_MAX) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Текст для рамки") },
            supportingText = {
                Text(
                    if (bad.isEmpty()) "${text.length}/$MESSAGE_MAX · текст на весь экран: чем короче, тем крупнее буквы. " +
                        "Русские и латинские буквы, цифры и ! ? : . , ' \" ( ) - / % + * ="
                    else "Рамка не нарисует: ${bad.joinToString(" ")} (таких символов нет в её шрифте)",
                )
            },
            isError = bad.isNotEmpty(),
            singleLine = true,
        )
        Button(onClick = { onShow(text) }, enabled = text.isNotBlank(), modifier = Modifier.align(Alignment.End)) {
            Text("Показать на рамке")
        }
    }
}

@Composable
private fun BrightnessCard(state: DigiFrameUiState, onAuto: () -> Unit, onPercent: (Int) -> Unit) {
    val requested = effectiveBrightness(state.control, state.status)
    val auto = requested == BRIGHTNESS_AUTO
    var slider by rememberSaveable(requested, state.status?.brightness) {
        mutableFloatStateOf((if (auto) state.status?.brightness ?: 100 else requested).toFloat())
    }
    SectionCard("Яркость") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Авто")
                Text(
                    "С 7:00 ярче, с 21:00 тусклее. В 7:00 и 21:00 ручная яркость сбрасывается",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = auto, onCheckedChange = { on -> if (on) onAuto() else onPercent(slider.toInt()) })
        }
        Text("${slider.toInt()}%", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = slider,
            onValueChange = { slider = it },
            onValueChangeFinished = { onPercent(slider.toInt()) },
            valueRange = 0f..100f,
            steps = 19,
        )
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}
