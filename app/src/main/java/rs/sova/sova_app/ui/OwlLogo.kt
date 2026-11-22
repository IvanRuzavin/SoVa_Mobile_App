package rs.sova.sova_app.ui

import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import rs.sova.sova_app.R

/** The SoVa owl. Winks every few seconds (and when tapped) to cheer you up. */
@OptIn(ExperimentalAnimationGraphicsApi::class)
@Composable
fun OwlLogo(modifier: Modifier = Modifier, size: Dp = 120.dp) {
    val image = AnimatedImageVector.animatedVectorResource(R.drawable.avd_owl_wink)
    var winking by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2500)
            winking = true
            delay(1200)
            winking = false
        }
    }
    Image(
        painter = rememberAnimatedVectorPainter(image, atEnd = winking),
        contentDescription = "Сова",
        modifier = modifier.size(size).clickable { winking = !winking },
    )
}
