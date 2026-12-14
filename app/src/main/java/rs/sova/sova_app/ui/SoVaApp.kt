package rs.sova.sova_app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import rs.sova.sova_app.activity.ActivityScreen
import rs.sova.sova_app.auth.AuthRepository
import rs.sova.sova_app.auth.LoginScreen
import rs.sova.sova_app.auth.shortName
import rs.sova.sova_app.calories.CaloriesScreen
import rs.sova.sova_app.chat.ChatScreen
import rs.sova.sova_app.digiframe.DigiFrameScreen
import rs.sova.sova_app.profile.Avatar
import rs.sova.sova_app.profile.LocalProfiles
import rs.sova.sova_app.profile.ProfileDialog
import rs.sova.sova_app.profile.ProfileRepository
import rs.sova.sova_app.profile.Profiles
import rs.sova.sova_app.shopping.ShoppingScreen

private enum class Tab(val label: String, val icon: ImageVector) {
    Chat("Чат", Icons.AutoMirrored.Filled.Chat),
    Shopping("Покупки", Icons.Filled.ShoppingCart),
    Activity("Спорт", Icons.AutoMirrored.Filled.DirectionsRun),
    Calories("Питание", Icons.Filled.Restaurant),
    Frame("Рамка", Icons.Filled.Schedule),
}

@Composable
fun SoVaApp() {
    val context = LocalContext.current
    val firebaseReady = remember { FirebaseApp.getApps(context).isNotEmpty() }
    if (!firebaseReady) {
        CenteredMessage("Firebase ещё не настроен.\nДобавьте app/google-services.json и пересоберите приложение.")
        return
    }

    val authRepository = remember { AuthRepository() }
    val user by authRepository.userFlow.collectAsState(initial = authRepository.currentUser)

    val signedIn = user
    if (signedIn == null) {
        Scaffold { padding -> LoginScreen(authRepository, Modifier.padding(padding)) }
    } else {
        MainTabs(signedIn, onSignOut = authRepository::signOut)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTabs(user: FirebaseUser, onSignOut: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(Tab.Chat) }
    var showProfile by remember { mutableStateOf(false) }
    val profileRepository = remember { ProfileRepository() }
    val profileMap by profileRepository.observeAll().collectAsState(initial = emptyMap())
    val profiles = Profiles(user.uid, profileMap)

    LaunchedEffect(user.uid) { profileRepository.ensureProfile(user.uid, user.shortName()) }

    CompositionLocalProvider(LocalProfiles provides profiles) {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(selected.label) },
                    actions = {
                        IconButton(onClick = { showProfile = true }) { Avatar(profiles.me, size = 32.dp) }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == selected,
                            onClick = { selected = tab },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            },
        ) { padding ->
            val contentModifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
            when (selected) {
                Tab.Chat -> ChatScreen(contentModifier)
                Tab.Shopping -> ShoppingScreen(contentModifier)
                Tab.Activity -> ActivityScreen(contentModifier)
                Tab.Calories -> CaloriesScreen(contentModifier)
                Tab.Frame -> DigiFrameScreen(contentModifier)
            }
        }
        if (showProfile) {
            ProfileDialog(
                repository = profileRepository,
                onSignOut = {
                    showProfile = false
                    onSignOut()
                },
                onDismiss = { showProfile = false },
            )
        }
    }
}

@Composable
private fun CenteredMessage(text: String) {
    Scaffold { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OwlLogo()
            Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
    }
}
