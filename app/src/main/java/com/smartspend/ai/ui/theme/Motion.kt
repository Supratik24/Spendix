package com.smartspend.ai.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

/*
 * The app's motion in one place, so every screen moves the same way:
 *  - appear():      cards and rows rise and fade in, one after another, the first time a screen shows them
 *  - pressScale():  anything tappable gives a little under the finger
 *  - AnimatedMoney: amounts count up to their value and roll when they change
 *  - animatedFraction(): progress bars fill instead of jumping
 * All of it switches off when the phone's "Remove animations" setting is on.
 */

/** True when the phone's animator scale is 0 ("Remove animations" in accessibility settings). */
@Composable
fun reduceMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/** Remembers what a screen has already shown, so things animate in once, not on every scroll. */
class AppearRegistry {
    private val seen = HashSet<Int>()
    private val createdAt = System.currentTimeMillis()
    private var burst = 0
    private var lastBurstAt = 0L

    /** null if already shown, else how long to wait before animating (staggered). */
    fun register(key: Int): Long? {
        if (!seen.add(key)) return null
        val now = System.currentTimeMillis()
        // Things that arrive together stagger; things scrolled into view later come in right away
        if (now - lastBurstAt > 350) burst = 0
        lastBurstAt = now
        // Only the first screenful staggers; rows scrolled into view later come in at once
        if (now - createdAt > 900) return 0L
        return (burst++).coerceAtMost(9) * 45L
    }
}

val LocalAppear = staticCompositionLocalOf { AppearRegistry() }

/** Gives everything inside a fresh "already shown" memory, e.g. one per screen or tab. */
@Composable
fun AppearScope(key: Any?, content: @Composable () -> Unit) {
    val reg = remember(key) { AppearRegistry() }
    CompositionLocalProvider(LocalAppear provides reg, content = content)
}

/** Rise and fade in the first time this is shown on the current screen. */
fun Modifier.appear(): Modifier = composed {
    val reduce = reduceMotion()
    val reg = LocalAppear.current
    val key = currentCompositeKeyHash
    val wait = remember(reg, key) { if (reduce) null else reg.register(key) }
    if (wait == null) return@composed this
    val p = remember(reg, key) { Animatable(0f) }
    LaunchedEffect(reg, key) {
        delay(wait)
        p.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 260f))
    }
    this.graphicsLayer {
        val v = p.value
        alpha = v.coerceIn(0f, 1f)
        translationY = (1f - v) * 28.dp.toPx()
        val s = 0.97f + 0.03f * v
        scaleX = s; scaleY = s
    }
}

/** Shrinks a little while pressed and springs back. Does not consume the tap. */
fun Modifier.pressScale(pressed: Float = 0.965f): Modifier = composed {
    if (reduceMotion()) return@composed this
    var down by remember { mutableStateOf(false) }
    val s by animateFloatAsState(
        if (down) pressed else 1f,
        if (down) spring(stiffness = Spring.StiffnessHigh) else spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "press"
    )
    this
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                down = true
                waitForUpOrCancellation()
                down = false
            }
        }
        .graphicsLayer { scaleX = s; scaleY = s }
}

/** A 0..1 value that eases to its target (and fills from 0 on first show). */
@Composable
fun animatedFraction(target: Float, durationMs: Int = 900): Float {
    val reduce = reduceMotion()
    var started by remember { mutableStateOf(reduce) }
    LaunchedEffect(Unit) { started = true }
    val v by animateFloatAsState(
        if (started) target.coerceIn(0f, 1f) else 0f,
        tween(if (reduce) 0 else durationMs, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "fraction"
    )
    return v
}

/** An amount that counts up from 0 the first time and rolls to new values after that. */
/** Last value each on-screen amount showed, so coming back to a screen doesn't count up from 0 again. */
private val lastShown = HashMap<Int, Long>()

@Composable
fun animatedPaise(target: Long, durationMs: Int = 900): Long {
    val reduce = reduceMotion()
    val key = currentCompositeKeyHash
    val anim = remember { Animatable(if (reduce) target.toFloat() else (lastShown[key] ?: 0L).toFloat()) }
    LaunchedEffect(target) {
        if (reduce) anim.snapTo(target.toFloat())
        else anim.animateTo(target.toFloat(), tween(durationMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        lastShown[key] = target
    }
    // Float has ~7 significant digits; snap to the exact value when done
    return if (anim.isRunning) anim.value.roundToLong() else target
}

/** Text of an amount that counts up, e.g. "₹12,430". */
@Composable
fun AnimatedMoney(
    paise: Long,
    modifier: Modifier = Modifier,
    prefix: String = "₹",
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    format: (Long) -> String,
) {
    val v = animatedPaise(paise)
    Text(prefix + format(v), modifier = modifier, style = style, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, maxLines = 1)
}
