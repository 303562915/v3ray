package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Sizes of the picker's parts. Kept as file-private values instead of call-site literals so the
 * touch math and the drawing cannot drift apart.
 */
private val ColorPreviewSize = 48.dp
private val HueHandleSize = 24.dp
private val HueRailHeight = 12.dp
private val HueTrackMaxWidth = 360.dp
private val SaturationValueHeight = 120.dp
private val SaturationValueCorner = 12.dp
private val SaturationValueMarker = 10.dp

/**
 * Picks one arbitrary accent colour, the way the theme page needs it: a preview swatch, a hue rail,
 * a saturation/brightness square and a `#RRGGBB` field that all edit the same HSV state.
 *
 * The dialog carries no title of its own — the caller already knows which slot it is editing — and
 * only uses [MaterialTheme.colorScheme] plus the colour being picked; the white/black stops inside
 * the gradients are the HSV construction itself, not theme colours.
 *
 * Confirm reports the picked colour and then dismisses, matching [ConfirmDialog]; every path that
 * leaves without confirming only calls [onDismiss], so a cancelled pick never changes the theme.
 */
@Composable
fun ColorPickerDialog(
    initialColor: Color,
    onConfirm: (Color) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialHsv = remember(initialColor) { colorToHsv(initialColor) }
    var hue by remember(initialColor) { mutableStateOf(initialHsv.first) }
    var saturation by remember(initialColor) { mutableStateOf(initialHsv.second) }
    var brightness by remember(initialColor) { mutableStateOf(initialHsv.third) }
    var hexDraft by remember(initialColor) { mutableStateOf(formatHex(initialColor)) }

    /** Applies an HSV edit from either slider and back-fills the hex field with the result. */
    fun commitColor(newHue: Float, newSaturation: Float, newBrightness: Float) {
        hue = newHue
        saturation = newSaturation
        brightness = newBrightness
        hexDraft = formatHex(hsvToColor(newHue, newSaturation, newBrightness))
    }

    val picked = hsvToColor(hue, saturation, brightness)

    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(ColorPreviewSize)
                        .clip(CircleShape)
                        .background(picked)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                )
                HueSlider(
                    hue = hue,
                    onHueChange = { newHue -> commitColor(newHue, saturation, brightness) }
                )
                SaturationValuePicker(
                    hue = hue,
                    saturation = saturation,
                    brightness = brightness,
                    onPick = { newSaturation, newBrightness ->
                        commitColor(hue, newSaturation, newBrightness)
                    }
                )
                OutlinedTextField(
                    value = hexDraft,
                    onValueChange = { raw ->
                        // Uppercase and cap the length first, so a paste can never carry more than
                        // one colour. Anything that is not on its way to `#RRGGBB` is dropped: the
                        // field keeps the previous text and the HSV state keeps the previous value.
                        val typed = raw.uppercase().take(7)
                        if (isPartialHex(typed)) {
                            hexDraft = typed
                            parseHexColor(typed)?.let { parsed ->
                                val hsv = colorToHsv(parsed)
                                hue = hsv.first
                                saturation = hsv.second
                                brightness = hsv.third
                            }
                        }
                    },
                    // A hex pattern is locale-neutral, so it is not a translatable string key.
                    placeholder = { Text("#RRGGBB") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        cursorColor = MaterialTheme.colorScheme.secondary,
                        selectionColors = TextSelectionColors(
                            handleColor = MaterialTheme.colorScheme.secondary,
                            backgroundColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                        )
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm(hsvToColor(hue, saturation, brightness))
                onDismiss()
            }) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

/**
 * The hue rail: a six-stop HSV gradient with a draggable handle riding it.
 *
 * Both the rail and the handle are drawn on one canvas so the handle sits exactly where the touch
 * math puts it; the handle centre is inset by its own radius, which is also what [hueAt] inverts, so
 * the extreme ends of the rail are reachable without the handle hanging over the dialog edge.
 */
@Composable
private fun HueSlider(
    hue: Float,
    onHueChange: (Float) -> Unit,
) {
    val spectrum = remember { List(7) { hueIndex -> hsvToColor(hueIndex * 60f, 1f, 1f) } }

    Canvas(
        modifier = Modifier
            .widthIn(max = HueTrackMaxWidth)
            .fillMaxWidth()
            .height(HueHandleSize)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        onHueChange(hueAt(offset.x, size.width.toFloat(), HueHandleSize.toPx() / 2f))
                    },
                    onDrag = { change, _ ->
                        onHueChange(
                            hueAt(change.position.x, size.width.toFloat(), HueHandleSize.toPx() / 2f)
                        )
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onHueChange(hueAt(offset.x, size.width.toFloat(), HueHandleSize.toPx() / 2f))
                }
            }
    ) {
        val railHeight = HueRailHeight.toPx()
        val railTop = (size.height - railHeight) / 2f
        drawRoundRect(
            brush = Brush.horizontalGradient(spectrum),
            topLeft = Offset(0f, railTop),
            size = Size(size.width, railHeight),
            cornerRadius = CornerRadius(railHeight / 2f)
        )

        val handleRadius = HueHandleSize.toPx() / 2f
        val center = Offset(hueCenterX(hue, size.width, handleRadius), size.height / 2f)
        drawCircle(color = hsvToColor(hue, 1f, 1f), radius = handleRadius, center = center)
        drawCircle(
            color = Color.White,
            radius = handleRadius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

/**
 * The saturation/brightness square for the current [hue]: white to the pure hue across, transparent
 * to black down. Tapping or dragging anywhere in it picks both values at once, and the marker shows
 * where the current colour sits.
 */
@Composable
private fun SaturationValuePicker(
    hue: Float,
    saturation: Float,
    brightness: Float,
    onPick: (saturation: Float, brightness: Float) -> Unit,
) {
    val hueColor = hsvToColor(hue, 1f, 1f)

    /** Turns a touch position into a saturation (0 left to 1 right) and brightness (1 top to 0). */
    fun emit(x: Float, y: Float, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        onPick(
            (x / width).coerceIn(0f, 1f),
            (1f - y / height).coerceIn(0f, 1f)
        )
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(SaturationValueHeight)
            .clip(RoundedCornerShape(SaturationValueCorner))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        emit(offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                    },
                    onDrag = { change, _ ->
                        emit(
                            change.position.x,
                            change.position.y,
                            size.width.toFloat(),
                            size.height.toFloat()
                        )
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    emit(offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                }
            }
    ) {
        drawRect(brush = Brush.horizontalGradient(listOf(Color.White, hueColor)))
        drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))

        val markerRadius = SaturationValueMarker.toPx() / 2f
        // A square narrower than the marker would make the bounds cross; fall back to its middle.
        val insetX = markerRadius.coerceAtMost(size.width / 2f)
        val insetY = markerRadius.coerceAtMost(size.height / 2f)
        val center = Offset(
            x = (saturation * size.width).coerceIn(insetX, size.width - insetX),
            y = ((1f - brightness) * size.height).coerceIn(insetY, size.height - insetY)
        )
        drawCircle(
            color = hsvToColor(hue, saturation, brightness),
            radius = markerRadius,
            center = center
        )
        drawCircle(
            color = Color.White,
            radius = markerRadius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

/** The handle centre for [hue] on a rail of [widthPx], inset by [radiusPx] so it stays inside. */
private fun hueCenterX(hue: Float, widthPx: Float, radiusPx: Float): Float {
    val travel = (widthPx - radiusPx * 2f).coerceAtLeast(0f)
    return radiusPx + travel * (hue.coerceIn(0f, 360f) / 360f)
}

/** The inverse of [hueCenterX]: the hue (0–360°) under a touch at [x]. */
private fun hueAt(x: Float, widthPx: Float, radiusPx: Float): Float {
    val travel = (widthPx - radiusPx * 2f).coerceAtLeast(0f)
    if (travel <= 0f) return 0f
    return ((x - radiusPx) / travel).coerceIn(0f, 1f) * 360f
}

/**
 * HSV to an opaque sRGB [Color], computed by hand so the picker does not depend on
 * `android.graphics.Color` (absent on the JVM, which keeps these functions unit-testable).
 *
 * [h] is degrees and wraps; [s] and [v] are clamped to 0–1.
 */
internal fun hsvToColor(h: Float, s: Float, v: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val saturation = s.coerceIn(0f, 1f)
    val value = v.coerceIn(0f, 1f)
    val chroma = value * saturation
    val second = chroma * (1f - abs((hue / 60f) % 2f - 1f))
    val (red, green, blue) = when {
        hue < 60f -> Triple(chroma, second, 0f)
        hue < 120f -> Triple(second, chroma, 0f)
        hue < 180f -> Triple(0f, chroma, second)
        hue < 240f -> Triple(0f, second, chroma)
        hue < 300f -> Triple(second, 0f, chroma)
        else -> Triple(chroma, 0f, second)
    }
    val match = value - chroma
    return Color(red + match, green + match, blue + match, 1f)
}

/**
 * [color] as hue (0–360°), saturation and value (both 0–1). A neutral colour has no hue to report,
 * so it comes back as 0° with zero saturation rather than an arbitrary angle.
 */
internal fun colorToHsv(color: Color): Triple<Float, Float, Float> {
    val red = color.red
    val green = color.green
    val blue = color.blue
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val delta = max - min
    val degrees = when {
        delta <= 0f -> 0f
        max == red -> 60f * (((green - blue) / delta) % 6f)
        max == green -> 60f * (((blue - red) / delta) + 2f)
        else -> 60f * (((red - green) / delta) + 4f)
    }
    return Triple(
        if (degrees < 0f) degrees + 360f else degrees,
        if (max <= 0f) 0f else delta / max,
        max
    )
}

/**
 * The colour [text] describes, or `null` when it is not a complete `#RRGGBB` value.
 *
 * The leading `#` is optional and either case is accepted; `#RGB` shorthand and alpha are not, so a
 * caller can treat `null` as "the user is still typing" and keep its previous colour.
 */
internal fun parseHexColor(text: String): Color? {
    val body = text.trim().removePrefix("#")
    if (body.length != 6 || !body.all { it.isHexDigit() }) return null
    val rgb = body.toIntOrNull(16) ?: return null
    return Color(
        red = ((rgb shr 16) and 0xFF) / 255f,
        green = ((rgb shr 8) and 0xFF) / 255f,
        blue = (rgb and 0xFF) / 255f,
        alpha = 1f
    )
}

/** [color] as an uppercase `#RRGGBB` label; alpha is dropped because the theme seed is opaque. */
internal fun formatHex(color: Color): String = buildString(7) {
    append('#')
    intArrayOf(
        (color.red * 255f).roundToInt().coerceIn(0, 255),
        (color.green * 255f).roundToInt().coerceIn(0, 255),
        (color.blue * 255f).roundToInt().coerceIn(0, 255)
    ).forEach { channel -> append(channel.toString(16).padStart(2, '0')) }
}.uppercase()

/** True for text that is empty or a `#` plus at most six hex digits, i.e. still being typed. */
private fun isPartialHex(text: String): Boolean {
    val body = text.removePrefix("#")
    return body.length <= 6 && body.all { it.isHexDigit() }
}

private fun Char.isHexDigit(): Boolean =
    this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
