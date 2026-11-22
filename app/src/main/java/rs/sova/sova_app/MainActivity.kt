package rs.sova.sova_app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import rs.sova.sova_app.ui.SoVaApp
import rs.sova.sova_app.ui.theme.SoVa_AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen() // winking-owl splash (Theme.SoVa_App.Starting)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SoVa_AppTheme {
                SoVaApp()
            }
        }
    }
}
