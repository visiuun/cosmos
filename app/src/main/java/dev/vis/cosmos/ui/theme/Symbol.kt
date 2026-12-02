package dev.vis.cosmos.ui.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** One glyph of the bundled Material Symbols font, see [Symbols]. */
@JvmInline
value class SymbolGlyph(val codePoint: Int) {
    val text: String get() = String(Character.toChars(codePoint))
}

/**
 * The four axes of the Material Symbols variable font.
 *
 * @param fill 0 = outlined, 1 = filled. Animating it is the standard way to show selection.
 * @param weight stroke weight, 100..700. Should roughly match the weight of the text next to the icon.
 * @param grade fine weight adjustment, -50..200. Material recommends -25 for light icons on a dark
 *   background, where glow makes strokes look heavier than they are.
 * @param opticalSize 20..48. Should equal the drawn size in dp, so small icons get simpler, sturdier forms.
 */
data class SymbolAxes(
    val fill: Float = 0f,
    val weight: Float = 400f,
    val grade: Float = 0f,
    val opticalSize: Float = 24f,
)

/**
 * Variation instances of the symbol font. Creating a Typeface for an axis combination is not free, so
 * axes are quantised (finely enough that an animation still looks continuous) and the instances cached.
 */
private object SymbolTypefaces {
    private const val ASSET = "fonts/material_symbols_rounded.ttf"
    private const val FILL_STEPS = 12
    private const val WEIGHT_STEP = 25
    private const val GRADE_STEP = 25
    private const val OPSZ_STEP = 4

    private val cache = object : LinkedHashMap<Int, Typeface>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Typeface>?) = size > 160
    }

    fun get(context: Context, axes: SymbolAxes): Typeface {
        val fill = (axes.fill.coerceIn(0f, 1f) * FILL_STEPS).roundToInt()
        val weight = (axes.weight.coerceIn(100f, 700f) / WEIGHT_STEP).roundToInt()
        val grade = (axes.grade.coerceIn(-50f, 200f) / GRADE_STEP).roundToInt()
        val opsz = (axes.opticalSize.coerceIn(20f, 48f) / OPSZ_STEP).roundToInt()
        // fill 0..12, weight 4..28, grade -2..8 (+2), opsz 5..12
        val key = fill or (weight shl 4) or ((grade + 2) shl 9) or (opsz shl 13)
        return synchronized(cache) {
            cache.getOrPut(key) {
                Typeface.Builder(context.assets, ASSET)
                    .setFontVariationSettings(
                        "'FILL' ${fill.toFloat() / FILL_STEPS}, 'wght' ${weight * WEIGHT_STEP}, " +
                            "'GRAD' ${grade * GRADE_STEP}, 'opsz' ${opsz * OPSZ_STEP}"
                    )
                    .build()
            }
        }
    }
}

/**
 * Draws a Material Symbol.
 *
 * @param contentDescription what the icon means, for TalkBack. Pass null when the icon only decorates a
 *   label that already says it.
 * @param grade defaults to -25 on dark themes and 0 on light ones.
 */
@Composable
fun Symbol(
    glyph: SymbolGlyph,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    fill: Float = 0f,
    weight: Float = 400f,
    grade: Float = CosmosTheme.environment.symbolGrade,
) {
    val axes = SymbolAxes(fill, weight, grade, size.value)
    SymbolLayout(glyph, contentDescription, modifier, size, tint = { tint }, axes = { axes })
}

/**
 * A symbol with an inactive and an active state. Becoming active fills the glyph and thickens it, the
 * same change in emphasis that an emphasized type style makes next to its baseline partner.
 */
@Composable
fun StatefulSymbol(
    glyph: SymbolGlyph,
    active: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    inactiveWeight: Float = 400f,
    activeWeight: Float = 600f,
) {
    val motion = CosmosTheme.motion
    val baseGrade = CosmosTheme.environment.symbolGrade
    val progress by animateFloatAsState(if (active) 1f else 0f, motion.effect(), label = "symbol")
    val color by animateColorAsState(tint, motion.effect(), label = "symbolTint")
    val opsz = size.value
    SymbolLayout(
        glyph, contentDescription, modifier, size,
        tint = { color },
        axes = {
            val p = progress.coerceIn(0f, 1f)
            SymbolAxes(
                fill = p,
                weight = inactiveWeight + (activeWeight - inactiveWeight) * p,
                // A filled glyph has no counters to clog, so it can take the grade back up.
                grade = baseGrade + (0f - baseGrade) * p,
                opticalSize = opsz,
            )
        },
    )
}

/** Shared drawing: [tint] and [axes] are read in the draw phase, so animating them never recomposes. */
@Composable
private fun SymbolLayout(
    glyph: SymbolGlyph,
    contentDescription: String?,
    modifier: Modifier,
    size: Dp,
    tint: () -> Color,
    axes: () -> SymbolAxes,
) {
    val context = LocalContext.current.applicationContext
    val text = remember(glyph) { glyph.text }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG) }
    val semantics = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    } else {
        Modifier.clearAndSetSemantics { }
    }
    Box(
        modifier
            .size(size)
            .then(semantics)
            .drawBehind {
                val px = minOf(this.size.width, this.size.height)
                paint.typeface = SymbolTypefaces.get(context, axes())
                paint.textSize = px
                paint.color = tint().toArgb()
                // Glyphs fill the em square, which sits on the baseline: baseline = bottom of the box.
                val left = (this.size.width - px) / 2f
                val baseline = (this.size.height + px) / 2f
                drawIntoCanvas { it.nativeCanvas.drawText(text, left, baseline, paint) }
            }
    )
}
