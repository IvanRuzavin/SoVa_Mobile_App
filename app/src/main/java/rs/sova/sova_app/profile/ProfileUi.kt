package rs.sova.sova_app.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Both profiles plus who "I" am. Provided once in SoVaApp, read anywhere. */
data class Profiles(val myUid: String = "", val byUid: Map<String, Profile> = emptyMap()) {
    val me: Profile? get() = byUid[myUid]
    val partner: Profile? get() = byUid.values.firstOrNull { it.uid != myUid }
    fun nameOf(uid: String, fallback: String = "Партнёр"): String =
        byUid[uid]?.name?.takeIf { it.isNotBlank() } ?: fallback
}

val LocalProfiles = compositionLocalOf { Profiles() }

private val avatarColors = listOf(Color(0xFF5E35B1), Color(0xFF00897B), Color(0xFFD81B60), Color(0xFFF4511E))

/** Round profile photo, or the first letter of the name on a coloured circle. */
@Composable
fun Avatar(profile: Profile?, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    val image = profile?.avatar
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = profile.name,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(CircleShape),
        )
    } else {
        val name = profile?.name.orEmpty()
        val color = avatarColors[(profile?.uid?.hashCode() ?: 0).mod(avatarColors.size)]
        Box(modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Text(
                name.firstOrNull()?.uppercase() ?: "🦉",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.45f).sp,
            )
        }
    }
}

/** "Я / Partner" switch with avatars, used on the Activity and Calories tabs. */
@Composable
fun PersonSwitcher(selectedUid: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val profiles = LocalProfiles.current
    val people = listOfNotNull(profiles.myUid.takeIf { it.isNotEmpty() }, profiles.partner?.uid)
    if (people.size < 2) return
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        people.forEachIndexed { index, uid ->
            SegmentedButton(
                selected = uid == selectedUid,
                onClick = { onSelect(uid) },
                shape = SegmentedButtonDefaults.itemShape(index, people.size),
                icon = { Avatar(profiles.byUid[uid], size = 24.dp) },
                label = { Text(if (uid == profiles.myUid) "Я" else profiles.nameOf(uid)) },
            )
        }
    }
}

@Composable
fun ProfileDialog(
    repository: ProfileRepository,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    val profiles = LocalProfiles.current
    val me = profiles.me
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(me?.name.orEmpty()) }
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            uploading = true
            scope.launch {
                try {
                    repository.setAvatar(profiles.myUid, context.contentResolver, uri)
                    error = null
                } catch (e: Exception) {
                    error = "Не удалось загрузить фото: ${e.localizedMessage}"
                } finally {
                    uploading = false
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Мой профиль") },
        text = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Avatar(me, size = 96.dp, modifier = Modifier.clickable {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                    if (uploading) CircularProgressIndicator()
                }
                Row {
                    TextButton(onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("Выбрать фото") }
                    if (me?.avatar != null) {
                        TextButton(onClick = { repository.removeAvatar(profiles.myUid) }) { Text("Удалить фото") }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(20) },
                    label = { Text("Имя") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onSignOut) { Text("Выйти из аккаунта", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    if (name.trim() != me?.name) repository.setName(profiles.myUid, name)
                    onDismiss()
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
