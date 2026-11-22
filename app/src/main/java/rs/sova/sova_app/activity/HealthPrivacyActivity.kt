package rs.sova.sova_app.activity

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import rs.sova.sova_app.ui.theme.SoVa_AppTheme

/** Shown by Health Connect when the user asks how SoVa uses their health data. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SoVa_AppTheme {
                Scaffold { padding ->
                    Column(
                        Modifier.padding(padding).fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Как SoVa использует данные о здоровье", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "SoVa читает из Health Connect шаги, тренировки, сожжённые калории и сон, " +
                                "чтобы считать XP, уровни, серии и достижения."
                        )
                        Text(
                            "Дневные итоги (шаги, калории, сон) видны только вашему партнёру " +
                                "через закрытую базу Firebase приложения."
                        )
                        Text("Доступ можно отозвать в настройках Health Connect в любой момент.")
                    }
                }
            }
        }
    }
}
