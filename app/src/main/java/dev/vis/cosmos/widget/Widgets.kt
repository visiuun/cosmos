package dev.vis.cosmos.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.vis.cosmos.MainActivity
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Body
import dev.vis.cosmos.astro.Coordinates
import dev.vis.cosmos.astro.Ephemeris
import dev.vis.cosmos.astro.Observer
import dev.vis.cosmos.astro.PassPredictor
import dev.vis.cosmos.astro.RiseSet
import dev.vis.cosmos.astro.Sgp4
import dev.vis.cosmos.astro.Tle
import dev.vis.cosmos.data.conditions.ConditionsRepository
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Inputs shared by the widgets, read straight from the app's stores (no network from a widget). */
private object WidgetData {
    fun observer(context: Context): Observer {
        val p = context.getSharedPreferences("cosmos_location", Context.MODE_PRIVATE)
        if (!p.contains("lat")) return Observer(51.4779, -0.0015)
        return Observer(p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble(), p.getFloat("alt", 0f).toDouble())
    }

    fun place(context: Context): String? =
        context.getSharedPreferences("cosmos_location", Context.MODE_PRIVATE).getString("name", null)

    /** The ISS elements, scanned out of the cached (or bundled) element file without parsing all 15,000 sets. */
    fun iss(context: Context): Sgp4? {
        val file = File(context.filesDir, "tle/active.tle")
        val text = if (file.exists()) file.readText() else context.assets.open("tle/active.tle").bufferedReader().readText()
        val lines = text.lines()
        val i = lines.indexOfFirst { it.startsWith("1 25544") }
        if (i < 1 || i + 1 >= lines.size) return null
        return Tle.parse(lines[i - 1], lines[i], lines[i + 1])?.let(::Sgp4)
    }

    fun clock(context: Context, millis: Long): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
    }

    fun day(millis: Long): String =
        DateTimeFormatter.ofPattern("EEE", Locale.getDefault()).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
}

/** The Moon at its phase, drawn into a bitmap: a bright limb on a dark disc, shaped like the app's badge. */
private fun moonBitmap(illumination: Double, waxing: Boolean, sizePx: Int, lit: Int, dark: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val r = sizePx / 2f * 0.92f
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = dark
    c.drawCircle(cx, cy, r, paint)
    paint.color = lit
    val k = illumination.toFloat().coerceIn(0f, 1f)
    if (k > 0.995f) {
        c.drawCircle(cx, cy, r, paint)
    } else if (k > 0.005f) {
        val half = r * abs(1f - 2f * k)
        val path = Path()
        path.arcTo(RectF(cx - r, cy - r, cx + r, cy + r), -90f, 180f, true)
        path.arcTo(RectF(cx - half, cy - r, cx + half, cy + r), 90f, if (k < 0.5f) -180f else 180f, false)
        path.close()
        if (!waxing) {
            val m = android.graphics.Matrix().apply { setScale(-1f, 1f, cx, cy) }
            path.transform(m)
        }
        c.drawPath(path, paint)
    }
    return bmp
}

@Composable
private fun Tile(modifier: GlanceModifier, label: String, value: String, supporting: String? = null, accent: Boolean = false) {
    val colors = GlanceTheme.colors
    Column(
        modifier
            .background(if (accent) colors.primaryContainer else colors.surfaceVariant)
            .cornerRadius(20.dp)
            .padding(12.dp),
    ) {
        Text(label, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (accent) colors.onPrimaryContainer else colors.onSurfaceVariant), maxLines = 1)
        Text(value, style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = if (accent) colors.onPrimaryContainer else colors.onSurface), maxLines = 1)
        if (supporting != null) {
            Text(supporting, style = TextStyle(fontSize = 11.sp, color = if (accent) colors.onPrimaryContainer else colors.onSurfaceVariant), maxLines = 2)
        }
    }
}

/** Moon phase, illumination and moonrise/set. */
class MoonWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val obs = WidgetData.observer(context)
        val now = System.currentTimeMillis()
        val p = Ephemeris.position(Body.MOON, now, obs)
        val rs = RiseSet.forBody(Body.MOON, now, obs)
        val night = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val bmp = moonBitmap(p.illumination, p.phase < 0.5, 256, if (night) 0xFFF1F3F8.toInt() else 0xFFFFFFFF.toInt(), if (night) 0xFF22252C.toInt() else 0xFF3A3F4A.toInt())
        val name = Ephemeris.moonPhaseName(p.phase)
        val pct = (p.illumination * 100).roundToInt()
        val next = when {
            rs.rise != null && (rs.set == null || rs.rise < rs.set) -> context.getString(R.string.widget_moon_rises, WidgetData.clock(context, rs.rise))
            rs.set != null -> context.getString(R.string.widget_moon_sets, WidgetData.clock(context, rs.set))
            else -> ""
        }
        val spoken = context.getString(R.string.tonight_moon_spoken, name, pct)
        val pctText = context.getString(R.string.tonight_percent, pct)
        provideContent {
            GlanceTheme {
                val colors = GlanceTheme.colors
                Row(
                    GlanceModifier.fillMaxSize().background(colors.widgetBackground).cornerRadius(28.dp).padding(14.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(ImageProvider(bmp), contentDescription = spoken, modifier = GlanceModifier.size(72.dp))
                    Spacer(GlanceModifier.width(12.dp))
                    Column {
                        Text(pctText, style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, color = colors.onSurface))
                        Text(name, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary), maxLines = 1)
                        if (next.isNotEmpty()) Text(next, style = TextStyle(fontSize = 12.sp, color = colors.onSurfaceVariant), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Tonight at a glance: the next ISS pass, planets up now, and cloud cover. */
class TonightWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val obs = WidgetData.observer(context)
        val now = System.currentTimeMillis()
        val pass = runCatching {
            WidgetData.iss(context)?.let { PassPredictor.passes(it, obs, now, hours = 48, minElevation = 15.0, limit = 6) }
        }.getOrNull().orEmpty()
        val nextPass = pass.firstOrNull { it.visible } ?: pass.firstOrNull()
        val planets = listOf(Body.VENUS, Body.JUPITER, Body.MARS, Body.SATURN, Body.MERCURY)
            .map { it to Ephemeris.position(it, now, obs) }
            .filter { it.second.horizontal.altitude > 5 }
        val conditions = ConditionsRepository(context).cached()
        val cloud = conditions?.hours?.filter { it.epochMillis in now..(now + 8 * 3600_000L) }?.map { it.cloudCover }?.average()
        val place = WidgetData.place(context) ?: context.getString(R.string.widget_your_sky)
        val passText = nextPass?.let { "${WidgetData.day(it.rise)} ${WidgetData.clock(context, it.rise)}" } ?: context.getString(R.string.widget_none_soon)
        val passSub = nextPass?.let {
            context.getString(
                if (it.visible) R.string.widget_pass_sub_visible else R.string.widget_pass_sub,
                it.maxElevation.roundToInt(), Coordinates.compassPoint(it.riseAzimuth), Coordinates.compassPoint(it.setAzimuth),
            )
        }
        val issLabel = context.getString(R.string.widget_next_iss)
        val planetsLabel = context.getString(R.string.widget_planets_up)
        val planetsText = if (planets.isEmpty()) context.getString(R.string.widget_none) else planets.joinToString(" ") { it.first.displayName.take(3) }
        val cloudsLabel = context.getString(R.string.cond_clouds)
        val cloudText = cloud?.let { context.getString(R.string.tonight_percent, it.roundToInt()) } ?: "—"
        provideContent {
            GlanceTheme {
                val colors = GlanceTheme.colors
                Column(
                    GlanceModifier.fillMaxSize().background(colors.widgetBackground).cornerRadius(28.dp).padding(12.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                ) {
                    Text(place, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant), maxLines = 1,
                        modifier = GlanceModifier.padding(start = 4.dp, bottom = 6.dp))
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        Tile(GlanceModifier.defaultWeight().fillMaxHeight(), issLabel, passText, passSub, accent = true)
                        Spacer(GlanceModifier.width(6.dp))
                        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                            Tile(
                                GlanceModifier.fillMaxWidth().defaultWeight(), planetsLabel, planetsText,
                            )
                            Spacer(GlanceModifier.height(6.dp))
                            Tile(GlanceModifier.fillMaxWidth().defaultWeight(), cloudsLabel, cloudText)
                        }
                    }
                }
            }
        }
    }
}

class MoonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoonWidget()
}

class TonightWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TonightWidget()
}

@Suppress("unused")
private val unusedBox: (@Composable () -> Unit) = { Box {} }
