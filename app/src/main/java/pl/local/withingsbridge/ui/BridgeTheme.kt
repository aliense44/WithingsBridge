package pl.local.withingsbridge.ui

import pl.local.withingsbridge.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object BridgePalette {
    val background = Color(0xFF050E1A)
    val backgroundLift = Color(0xFF071A2B)
    val surface = Color(0xFF08243A)
    val surfaceRaised = Color(0xFF0C3150)
    val surfaceHighlight = Color(0xFF163A51)
    val outline = Color(0xFF28516A)
    val text = Color(0xFFF3F8FC)
    val textSecondary = Color(0xFFA9BBC9)
    val cyan = Color(0xFF27E6FF)
    val cyanBright = Color(0xFF6DF0FF)
    val blue = Color(0xFF3487FF)
    val teal = Color(0xFF19D4C1)
    val green = Color(0xFF52D6A3)
    val error = Color(0xFFFF9E9E)
}

internal object BridgeSpacing {
    val page = 18.dp
    val compact = 8.dp
    val regular = 14.dp
    val large = 22.dp
    val card = 22.dp
}

private val bridgeGradient = Brush.linearGradient(
    colors = listOf(BridgePalette.surfaceRaised, BridgePalette.surface, BridgePalette.backgroundLift),
)
private val bridgeBorder = Brush.linearGradient(
    colors = listOf(BridgePalette.cyan.copy(alpha = 0.30f), BridgePalette.outline.copy(alpha = 0.48f)),
)

@Composable
internal fun BridgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BridgePalette.cyan,
            onPrimary = Color(0xFF00313B),
            primaryContainer = Color(0xFF123A4B),
            onPrimaryContainer = BridgePalette.text,
            secondary = Color(0xFF46B8D7),
            onSecondary = Color(0xFF06232C),
            tertiary = BridgePalette.teal,
            onTertiary = Color(0xFF052820),
            background = BridgePalette.background,
            onBackground = BridgePalette.text,
            surface = BridgePalette.surface,
            onSurface = BridgePalette.text,
            surfaceVariant = BridgePalette.surfaceRaised,
            onSurfaceVariant = BridgePalette.textSecondary,
            surfaceTint = BridgePalette.cyan,
            surfaceBright = Color(0xFF1B3B50),
            surfaceDim = BridgePalette.background,
            surfaceContainerLowest = Color(0xFF04131F),
            surfaceContainerLow = BridgePalette.backgroundLift,
            surfaceContainer = BridgePalette.surface,
            surfaceContainerHigh = BridgePalette.surfaceRaised,
            surfaceContainerHighest = BridgePalette.surfaceHighlight,
            outline = BridgePalette.outline,
            outlineVariant = BridgePalette.outline.copy(alpha = 0.65f),
            error = BridgePalette.error,
            onError = Color(0xFF410002),
        ),
        typography = Typography().copy(
            displayMedium = Typography().displayMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            headlineLarge = Typography().headlineLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            headlineMedium = Typography().headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            titleLarge = Typography().titleLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            bodySmall = Typography().bodySmall.copy(fontFeatureSettings = "tnum"),
            labelSmall = Typography().labelSmall.copy(fontFeatureSettings = "tnum"),
            titleMedium = Typography().titleMedium.copy(fontWeight = FontWeight.SemiBold),
            labelLarge = Typography().labelLarge.copy(fontWeight = FontWeight.SemiBold),
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
            extraLarge = RoundedCornerShape(30.dp),
        ),
        content = content,
    )
}

@Composable
internal fun BridgeCard(
    modifier: Modifier = Modifier,
    featured: Boolean = false,
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(if (featured) 28.dp else BridgeSpacing.card)
    Surface(
        modifier = modifier.clip(shape).border(1.dp, bridgeBorder, shape),
        shape = shape,
        color = if (featured) Color.Transparent else BridgePalette.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().then(if (featured) Modifier.background(bridgeGradient) else Modifier).padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(BridgeSpacing.compact),
            content = content,
        )
    }
}

@Composable
internal fun StatusBadge(text: String, positive: Boolean = false, modifier: Modifier = Modifier) {
    val tint = if (positive) BridgePalette.green else BridgePalette.cyan
    Row(
        modifier.clip(CircleShape).background(tint.copy(alpha = 0.13f)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
        Text(text, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MetricCard(
    label: String,
    value: String,
    unit: String? = null,
    detail: String? = null,
    modifier: Modifier = Modifier,
) {
    BridgeCard(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (unit != null) Text(unit, modifier = Modifier.padding(bottom = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun DeviceCard(
    model: String,
    status: String,
    lastSync: String,
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
    syncLabel: String = androidx.compose.ui.res.stringResource(R.string.sync_now),
    syncEnabled: Boolean = true,
    positive: Boolean = false,
) {
    BridgeCard(modifier, featured = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ScaleGlyph(Modifier.size(52.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(androidx.compose.ui.res.stringResource(R.string.scale_word), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(model, style = MaterialTheme.typography.titleLarge)
                StatusBadge(status, positive = positive)
            }
        }
        Text(androidx.compose.ui.res.stringResource(R.string.last_sync_line, lastSync), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PrimaryButton(syncLabel, onClick = onSync, enabled = syncEnabled, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun SyncStatusCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BridgeCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
internal fun MeasurementRow(
    title: String,
    subtitle: String,
    value: String,
    detail: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().border(1.dp, bridgeBorder, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        color = BridgePalette.surface,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (largeText) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleLarge, color = BridgePalette.cyan)
                }
            } else {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(value, style = MaterialTheme.typography.titleLarge, color = BridgePalette.cyan)
                }
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ProfileCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = BridgeCard(modifier, content = content)

@Composable
internal fun MetricChartCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = BridgeCard(modifier, content = content)

@Composable
internal fun PrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 54.dp),
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = BridgePalette.cyan, contentColor = Color(0xFF00313B)),
    ) {
        Text(label, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun SecondaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier.heightIn(min = 52.dp), enabled = enabled, shape = RoundedCornerShape(18.dp)) {
        Text(label, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}

internal enum class BridgeIconKind { HOME, HISTORY, ANALYSIS, PROFILE, MORE, SETTINGS, BODY, SCALE, TRASH, CALENDAR }

@Composable
internal fun BridgeIcon(kind: BridgeIconKind, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Canvas(modifier.size(24.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        fun line(vararg points: Pair<Float, Float>) {
            val path = Path().apply {
                points.forEachIndexed { index, point ->
                    val x = point.first * size.width
                    val y = point.second * size.height
                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(path, tint, style = stroke)
        }
        when (kind) {
            BridgeIconKind.HOME -> {
                line(.12f to .46f, .50f to .12f, .88f to .46f)
                drawRoundRect(tint, Offset(size.width * .23f, size.height * .43f), androidx.compose.ui.geometry.Size(size.width * .54f, size.height * .47f), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = stroke)
            }
            BridgeIconKind.HISTORY -> {
                drawRoundRect(tint, Offset(size.width * .20f, size.height * .13f), androidx.compose.ui.geometry.Size(size.width * .60f, size.height * .74f), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = stroke)
                line(.32f to .38f, .68f to .38f); line(.32f to .53f, .68f to .53f); line(.32f to .68f, .60f to .68f)
            }
            BridgeIconKind.ANALYSIS -> line(.10f to .68f, .30f to .54f, .47f to .60f, .67f to .30f, .90f to .40f)
            BridgeIconKind.PROFILE -> {
                drawCircle(tint, size.minDimension * .14f, Offset(size.width * .5f, size.height * .32f), style = stroke)
                val path = Path().apply { moveTo(size.width * .18f, size.height * .88f); cubicTo(size.width * .18f, size.height * .63f, size.width * .82f, size.height * .63f, size.width * .82f, size.height * .88f) }
                drawPath(path, tint, style = stroke)
            }
            BridgeIconKind.BODY -> {
                drawCircle(tint, size.minDimension * .11f, Offset(size.width * .5f, size.height * .18f), style = stroke)
                line(.5f to .32f, .5f to .62f); line(.28f to .42f, .72f to .42f)
                line(.5f to .62f, .34f to .90f); line(.5f to .62f, .66f to .90f)
            }
            BridgeIconKind.SCALE -> {
                drawRoundRect(tint, Offset(size.width * .12f, size.height * .14f), androidx.compose.ui.geometry.Size(size.width * .76f, size.height * .72f), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()), style = stroke)
                line(.32f to .42f, .50f to .58f, .68f to .42f)
            }
            BridgeIconKind.MORE -> listOf(.25f, .5f, .75f).forEach { drawCircle(tint, size.minDimension * .075f, Offset(size.width * .5f, size.height * it)) }
            BridgeIconKind.TRASH -> {
                line(.28f to .26f, .72f to .26f)
                line(.41f to .18f, .59f to .18f)
                drawRoundRect(
                    tint,
                    Offset(size.width * .33f, size.height * .30f),
                    androidx.compose.ui.geometry.Size(size.width * .34f, size.height * .52f),
                    androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                    style = stroke,
                )
                line(.45f to .40f, .45f to .72f)
                line(.55f to .40f, .55f to .72f)
            }
            BridgeIconKind.SETTINGS -> {
                drawCircle(tint, size.minDimension * .27f, Offset(size.width * .5f, size.height * .5f), style = stroke)
                drawCircle(tint, size.minDimension * .08f, Offset(size.width * .5f, size.height * .5f))
                (0 until 8).forEach { i ->
                    val a = Math.toRadians(i * 45.0)
                    val x = .5f + kotlin.math.cos(a).toFloat() * .40f
                    val y = .5f + kotlin.math.sin(a).toFloat() * .40f
                    drawLine(tint, Offset(size.width * x, size.height * y), Offset(size.width * (.5f + kotlin.math.cos(a).toFloat() * .32f), size.height * (.5f + kotlin.math.sin(a).toFloat() * .32f)), stroke.width, cap = StrokeCap.Round)
                }
            }
            BridgeIconKind.CALENDAR -> {
                drawRoundRect(tint, Offset(size.width * .16f, size.height * .20f), androidx.compose.ui.geometry.Size(size.width * .68f, size.height * .64f), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = stroke)
                line(.16f to .38f, .84f to .38f)
                line(.32f to .12f, .32f to .28f); line(.68f to .12f, .68f to .28f)
                listOf(.34f to .54f, .52f to .54f, .34f to .70f, .52f to .70f).forEach { drawCircle(tint, size.minDimension * .035f, Offset(size.width * it.first, size.height * it.second)) }
            }
        }
    }
}

@Composable
private fun ScaleGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier.size(52.dp)) {
        val cx = size.width / 2f
        val frame = RoundedCornerShape(14.dp)
        drawRoundRect(BridgePalette.cyan.copy(alpha = .10f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()))
        drawRoundRect(BridgePalette.cyan.copy(alpha = .85f), Offset(size.width * .18f, size.height * .16f), androidx.compose.ui.geometry.Size(size.width * .64f, size.height * .68f), androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()), style = Stroke(1.6.dp.toPx()))
        drawRoundRect(BridgePalette.cyan, Offset(cx - 8.dp.toPx(), size.height * .28f), androidx.compose.ui.geometry.Size(16.dp.toPx(), 5.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        drawLine(BridgePalette.teal.copy(alpha = .8f), Offset(size.width * .30f, size.height * .67f), Offset(size.width * .70f, size.height * .67f), 1.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** True when the user has disabled system animations (animator duration scale 0). Animations should then be skipped. */
@Composable
internal fun rememberAnimationsEnabled(): Boolean {
    val resolver = androidx.compose.ui.platform.LocalContext.current.contentResolver
    return androidx.compose.runtime.remember(resolver) {
        android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
}
