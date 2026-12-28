package app.morpho.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The wordmark: "morpho", lowercase, Inter SemiBold, tracked tight. Text only,
 * no symbol next to it.
 */
@Composable
fun Wordmark(
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    color: Color = LocalContentColor.current,
) {
    Text(
        text = "morpho",
        modifier = modifier,
        color = color,
        maxLines = 1,
        style = TextStyle(
            fontFamily = InterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = size,
            letterSpacing = (size.value * -0.045f).sp,
        ),
    )
}

/**
 * The wordmark with the weight moving from light to heavy across the word. Used
 * where the mark has room to be looked at.
 */
@Composable
fun WordmarkShifted(
    modifier: Modifier = Modifier,
    size: TextUnit = 46.sp,
    color: Color = LocalContentColor.current,
) {
    val weights = listOf(280, 350, 420, 500, 580, 680)
    Row(modifier = modifier) {
        "morpho".forEachIndexed { i, c ->
            Text(
                text = c.toString(),
                color = color,
                maxLines = 1,
                style = TextStyle(
                    fontFamily = InterFamily,
                    fontWeight = FontWeight(weights[i]),
                    fontSize = size,
                    letterSpacing = (size.value * -0.055f).sp,
                ),
            )
        }
    }
}

/**
 * «مورفو»: the outlined Arabic wordmark, drawn from the Android app's own path
 * data. A path, not a bitmap, so 26dp is 26dp of clean strokes rather than a
 * downscaled picture of them.
 */
@Composable
fun WordmarkArabic(
    modifier: Modifier = Modifier,
    height: Dp = 20.dp,
    color: Color = LocalContentColor.current,
) {
    val path = remember { PathParser().parsePathString(ARABIC_WORDMARK_PATH).toPath() }
    val ratio = ARABIC_WORDMARK_WIDTH / ARABIC_WORDMARK_HEIGHT
    Canvas(modifier = modifier.height(height).width(height * ratio)) {
        val scale = size.height / ARABIC_WORDMARK_HEIGHT
        withTransform({ scale(scale, scale, pivot = Offset.Zero) }) {
            drawPath(path, color)
        }
    }
}

/**
 * The wordmark for the language on screen: Arabic in Arabic, Latin everywhere
 * else. The two sizes are chosen per surface, as in the Android app: 26dp
 * against 20sp in the top bar, 33.6dp against 22sp in About.
 */
@Composable
fun AppBarWordmark(
    modifier: Modifier = Modifier,
    size: TextUnit = 20.sp,
    arabicHeight: Dp = 26.dp,
) {
    if (LocalLang.current == Lang.AR) {
        WordmarkArabic(modifier = modifier, height = arabicHeight)
    } else {
        Wordmark(modifier = modifier, size = size)
    }
}
