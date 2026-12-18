package com.smartir.remote.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.smartir.remote.domain.Cmd
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Buttons that keep sending while they are held. */
private val REPEATABLE = setOf(
    Cmd.VOLUME_UP, Cmd.VOLUME_DOWN, Cmd.CHANNEL_UP, Cmd.CHANNEL_DOWN, Cmd.UP, Cmd.DOWN, Cmd.LEFT, Cmd.RIGHT,
    Cmd.TEMP_UP, Cmd.TEMP_DOWN, Cmd.SPEED_UP, Cmd.SPEED_DOWN, Cmd.BRIGHTNESS_UP, Cmd.BRIGHTNESS_DOWN, "FORWARD", "REWIND",
)

/** A finger that starts to scroll moves within this time; a finger that presses a key does not. */
private const val HOLD_MS = 110L
private const val REPEAT_DELAY_MS = 350L
private const val REPEAT_MS = 130L

/** What the buttons of one remote can do right now. */
class KeyCtx(
    val available: Set<String>,
    val hidden: Set<String>,
    /** buttons the user confirmed as working */
    val verified: Set<String>,
    val editing: Boolean,
    val haptic: Boolean,
    /** key and whether this is a new press (false while it is held) */
    val onSend: (String, Boolean) -> Unit,
    val onEdit: (String) -> Unit,
) {
    fun shown(k: String?): Boolean = k != null && k in available && (k !in hidden || editing)
    fun any(vararg keys: String): Boolean = keys.any { shown(it) }
}

/**
 * One remote button. The signal goes out when the finger is lifted, or after a short hold for
 * repeating keys. A touch that turns into scrolling sends nothing.
 */
@Composable
fun RemoteKey(
    k: String, c: KeyCtx, modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    color: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    content: @Composable BoxScope.() -> Unit = { KeyFace(k) },
) {
    val scope = rememberCoroutineScope()
    val feedback = LocalHapticFeedback.current
    val ctx by rememberUpdatedState(c)
    val label = keyLabel(k)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, label = "key")
    Surface(
        color = if (pressed) lerp(color, contentColor, 0.22f) else color,
        contentColor = contentColor,
        shape = shape,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (k in c.hidden) 0.35f else 1f
            }
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = label
                onClick {
                    if (ctx.editing) ctx.onEdit(k) else ctx.onSend(k, true)
                    true
                }
            }
            .pointerInput(k) {
                detectTapGestures(onPress = {
                    pressed = true
                    var sent = false
                    fun send(first: Boolean) {
                        if (first && ctx.haptic) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        sent = true
                        ctx.onSend(k, first)
                    }
                    val hold = scope.launch {
                        if (ctx.editing || k !in REPEATABLE) return@launch
                        delay(HOLD_MS)
                        send(true)
                        delay(REPEAT_DELAY_MS)
                        while (true) { send(false); delay(REPEAT_MS) }
                    }
                    val released = tryAwaitRelease()
                    hold.cancel()
                    pressed = false
                    if (released && ctx.editing) ctx.onEdit(k) else if (released && !sent) send(true)
                })
            },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            content()
            if (k in c.verified) {
                Icon(Icons.Filled.Check, null, Modifier.align(Alignment.TopCenter).padding(3.dp).size(11.dp), tint = contentColor.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
fun KeyFace(k: String) {
    val icon = KEY_ICONS[k]
    if (icon != null) {
        Icon(icon, null, Modifier.size(28.dp))
    } else {
        val label = keyLabel(k)
        Text(
            label, Modifier.padding(horizontal = 4.dp),
            style = when {
                k.startsWith("NUM_") -> MaterialTheme.typography.headlineSmall
                label.length > 8 -> MaterialTheme.typography.labelMedium
                else -> MaterialTheme.typography.titleSmall
            },
            fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A key, or an empty slot of the same size so that every other key stays in its place. */
@Composable
fun KeyOrGap(k: String?, c: KeyCtx, modifier: Modifier, height: Dp) {
    val m = modifier.height(height)
    when {
        k == null || !c.shown(k) -> Spacer(m)
        k.startsWith("POWER") -> PowerKey(k, c, m)
        else -> {
            val tint = KEY_COLORS[k]
            if (tint != null) ColorKey(k, tint, c, m) else RemoteKey(k, c, m)
        }
    }
}

@Composable
fun PowerKey(k: String, c: KeyCtx, modifier: Modifier, shape: Shape = RoundedCornerShape(18.dp)) {
    val off = k != "POWER_ON"
    RemoteKey(
        k, c, modifier, shape,
        color = if (off) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (off) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
    )
}

@Composable
private fun ColorKey(k: String, tint: Color, c: KeyCtx, modifier: Modifier) {
    RemoteKey(k, c, modifier, color = tint, contentColor = if (isLight(tint)) Color(0xFF1B1B1B) else Color.White) {
        Text(
            keyLabel(k), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

private fun isLight(c: Color) = c.red * 0.299f + c.green * 0.587f + c.blue * 0.114f > 0.6f

/** A row of equal slots; nothing at all when none of its keys exists. */
@Composable
fun KeyRow(c: KeyCtx, height: Dp, vararg keys: String?) {
    if (keys.none { c.shown(it) }) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEach { KeyOrGap(it, c, Modifier.weight(1f), height) }
    }
}

/** Existing keys share the whole width, so a remote with few buttons has no holes. */
@Composable
fun KeyFill(c: KeyCtx, height: Dp, keys: List<String>, max: Int = 5) {
    keys.filter { c.shown(it) }.chunked(max).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { KeyOrGap(it, c, Modifier.weight(1f), height) }
        }
    }
}

/** Only the existing keys in equal columns. */
@Composable
fun KeyGrid(c: KeyCtx, keys: List<String>, columns: Int = 4, height: Dp = 52.dp) {
    keys.filter { c.shown(it) }.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { KeyOrGap(it, c, Modifier.weight(1f), height) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Two opposite keys in one tall pill, like on a real remote. */
@Composable
fun Rocker(up: String, down: String, label: String, icon: ImageVector?, c: KeyCtx, width: Dp, height: Dp) {
    if (!c.any(up, down)) { Spacer(Modifier.width(width)); return }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, shape = RoundedCornerShape(width / 2)) {
        Column(Modifier.width(width).height(height), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
            if (c.shown(up)) RemoteKey(up, c, Modifier.size(width), CircleShape) { Icon(Icons.Filled.Add, null, Modifier.size(28.dp)) } else Spacer(Modifier.size(width))
            if (icon != null) Icon(icon, null, Modifier.size(20.dp)) else Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (c.shown(down)) RemoteKey(down, c, Modifier.size(width), CircleShape) { Icon(Icons.Filled.Remove, null, Modifier.size(28.dp)) } else Spacer(Modifier.size(width))
        }
    }
}

/** Round navigation pad with OK in the middle. */
@Composable
fun DirectionPad(c: KeyCtx, size: Dp) {
    val pad = MaterialTheme.colorScheme.secondaryContainer
    val arrow = size * 0.3f
    Surface(color = pad, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, shape = CircleShape, modifier = Modifier.size(size)) {
        Box(Modifier.fillMaxSize().padding(2.dp)) {
            for ((k, place) in listOf(
                Cmd.UP to Alignment.TopCenter, Cmd.DOWN to Alignment.BottomCenter, Cmd.LEFT to Alignment.CenterStart, Cmd.RIGHT to Alignment.CenterEnd,
            )) {
                if (c.shown(k)) RemoteKey(k, c, Modifier.align(place).size(arrow), CircleShape, color = pad) { KEY_ICONS[k]?.let { Icon(it, null, Modifier.size(34.dp)) } }
            }
            if (c.shown(Cmd.OK)) {
                RemoteKey(
                    Cmd.OK, c, Modifier.align(Alignment.Center).size(size * 0.36f), CircleShape,
                    color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
                ) { Text("OK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
