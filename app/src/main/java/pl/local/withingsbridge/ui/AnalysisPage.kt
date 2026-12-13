package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.data.AnalysisMetric
import pl.local.withingsbridge.data.AnalysisPoint
import pl.local.withingsbridge.data.AnalysisRange
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementAnalysis
import pl.local.withingsbridge.data.MeasurementEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun AnalysisPage(records: List<MeasurementEntity>, profiles: List<LocalProfile>) {
    val unassignedLabel = "__unassigned__"
    var selectedProfile by remember(profiles) {
        mutableStateOf(profiles.firstOrNull()?.name ?: unassignedLabel)
    }
    var range by remember { mutableStateOf(AnalysisRange.DAYS_30) }
    val now = remember { System.currentTimeMillis() }
    val profile = profiles.firstOrNull { it.name == selectedProfile }
    val selectedRecords = remember(records, selectedProfile) {
        if (selectedProfile == unassignedLabel) records.filter { it.manualProfile.isNullOrBlank() }
        else records.filter { it.manualProfile.equals(selectedProfile, ignoreCase = true) }
    }
    val heightCm = profile?.heightCm
    val availableMetrics = remember(selectedRecords, heightCm) {
        MeasurementAnalysis.availableMetrics(selectedRecords, heightCm)
    }
    val summaryGroup = remember(selectedRecords) { pl.local.withingsbridge.data.MeasurementHistoryGrouper.group(selectedRecords).firstOrNull() }
    val latestWeight = summaryGroup?.records?.firstNotNullOfOrNull { it.weightKg }
    val latestBmi = latestWeight?.let { weight -> heightCm?.let { cm -> weight / ((cm / 100.0) * (cm / 100.0)) } }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Analiza", style = MaterialTheme.typography.headlineMedium)
            Text("Trendy zapisane lokalnie · wybierz jeden profil, aby nie łączyć danych różnych osób.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedProfile == unassignedLabel,
                onClick = { selectedProfile = unassignedLabel },
                label = { Text("Nieprzypisane") },
            )
            profiles.forEach { option ->
                FilterChip(
                    selected = selectedProfile == option.name,
                    onClick = { selectedProfile = option.name },
                    label = { Text(option.name) },
                )
            }
        }

        BodySummaryCard(
            profileName = profile?.name ?: "Nieprzypisane",
            latestWeight = latestWeight,
            latestBmi = latestBmi,
            heightConfigured = heightCm != null,
            recordedAt = summaryGroup?.measuredAtMillis,
        )

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnalysisRange.entries.forEach { option ->
                FilterChip(selected = range == option, onClick = { range = option }, label = { Text(option.label) })
            }
        }

        if (selectedRecords.isEmpty()) {
            BridgeCard(featured = true) {
                Text("Brak pomiarów dla tego profilu", style = MaterialTheme.typography.titleLarge)
                Text("Zapisane odczyty pojawią się tu po synchronizacji i przypisaniu ich do wybranego profilu.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (availableMetrics.isEmpty()) {
            BridgeCard {
                Text("Brak parametrów do analizy", style = MaterialTheme.typography.titleLarge)
                Text("Waga nie przekazała obsługiwanych wartości dla tego profilu.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            if (heightCm == null && selectedProfile != unassignedLabel && selectedRecords.any { it.weightKg != null }) {
                BridgeCard {
                    Text("BMI wymaga wzrostu profilu", style = MaterialTheme.typography.titleMedium)
                    Text("Dodaj wzrost w zakładce Profile. BMI jest wtedy wyliczane wyłącznie z zapisanego wzrostu i masy; nie jest pomiarem wykonanym przez wagę.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            availableMetrics.forEach { metric ->
                val points = remember(selectedRecords, range, metric, now, heightCm) {
                    MeasurementAnalysis.withinRange(
                        MeasurementAnalysis.points(selectedRecords, metric, heightCm),
                        range,
                        now,
                    )
                }
                if (points.isNotEmpty()) MetricAnalysisCard(metric, points)
            }
        }
        if (selectedRecords.isNotEmpty()) {
            Text("Sylwetka ma charakter ilustracyjny. WBS13 nie dostarcza pomiarów segmentalnych, więc wartości nie są przypisywane do części ciała.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text("Analiza nie jest poradą medyczną. BMI jest obliczane lokalnie i nie jest eksportowane jako pomiar wagi.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun BodySummaryCard(
    profileName: String,
    latestWeight: Double?,
    latestBmi: Double?,
    heightConfigured: Boolean,
    recordedAt: Long?,
) {
    BridgeCard(featured = true) {
        Text("Skład ciała", style = MaterialTheme.typography.titleLarge)
        Text(profileName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
        if (largeText) {
            BodySilhouette(Modifier.size(150.dp).align(Alignment.CenterHorizontally))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SummaryValue("Masa ciała", latestWeight?.let { "${formatAnalysisValue(it)} kg" } ?: "Brak danych")
                SummaryValue("BMI", latestBmi?.let { formatAnalysisValue(it) } ?: "—")
                if (latestBmi != null) Text("obliczone z profilu", color = BridgePalette.teal, style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                BodySilhouette(Modifier.size(132.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SummaryValue("Masa ciała", latestWeight?.let { "${formatAnalysisValue(it)} kg" } ?: "Brak danych")
                    SummaryValue("BMI", latestBmi?.let { formatAnalysisValue(it) } ?: "—")
                    if (latestBmi != null) Text("obliczone z profilu", color = BridgePalette.teal, style = MaterialTheme.typography.labelSmall)
                    else if (latestWeight != null && !heightConfigured && profileName != "Nieprzypisane") {
                        Text("Uzupełnij wzrost w Profilach", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        recordedAt?.let { Text("Ostatni odczyt · ${formatAnalysisDate(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SummaryValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = BridgePalette.text)
    }
}

@Composable
private fun BodySilhouette(modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = "Ilustracyjna sylwetka człowieka, bez danych segmentalnych" }) {
        val cx = size.width / 2f
        val cyan = BridgePalette.cyan
        val teal = BridgePalette.teal
        val glowStroke = Stroke(width = size.minDimension * .10f, cap = StrokeCap.Round)
        val lineStroke = Stroke(width = size.minDimension * .035f, cap = StrokeCap.Round)
        drawCircle(Color(0xFF0B3147), size.minDimension * .48f)
        drawCircle(Color(0xFF123C50).copy(alpha = .65f), size.minDimension * .40f, style = Stroke(size.minDimension * .012f))
        val body = Path().apply {
            moveTo(cx, size.height * .28f)
            cubicTo(cx * .77f, size.height * .30f, cx * .72f, size.height * .41f, cx * .73f, size.height * .53f)
            cubicTo(cx * .75f, size.height * .63f, cx * .84f, size.height * .70f, cx * .86f, size.height * .88f)
            moveTo(cx, size.height * .28f)
            cubicTo(cx * 1.23f, size.height * .30f, cx * 1.28f, size.height * .41f, cx * 1.27f, size.height * .53f)
            cubicTo(cx * 1.25f, size.height * .63f, cx * 1.16f, size.height * .70f, cx * 1.14f, size.height * .88f)
        }
        drawCircle(cyan.copy(alpha = .20f), size.minDimension * .095f, Offset(cx, size.height * .16f))
        drawCircle(cyan, size.minDimension * .065f, Offset(cx, size.height * .16f), style = Stroke(size.minDimension * .025f))
        drawPath(body, Brush.verticalGradient(listOf(cyan, teal, cyan)), style = glowStroke)
        drawPath(body, Color(0xFFDAFFFF), style = lineStroke)
        drawLine(cyan.copy(alpha = .75f), Offset(cx * .73f, size.height * .39f), Offset(cx * .26f, size.height * .60f), glowStroke.width * .55f, cap = StrokeCap.Round)
        drawLine(cyan.copy(alpha = .75f), Offset(cx * 1.27f, size.height * .39f), Offset(cx * 1.74f, size.height * .60f), glowStroke.width * .55f, cap = StrokeCap.Round)
        drawLine(Color(0xFFDAFFFF), Offset(cx * .73f, size.height * .39f), Offset(cx * .26f, size.height * .60f), lineStroke.width, cap = StrokeCap.Round)
        drawLine(Color(0xFFDAFFFF), Offset(cx * 1.27f, size.height * .39f), Offset(cx * 1.74f, size.height * .60f), lineStroke.width, cap = StrokeCap.Round)
        drawCircle(teal.copy(alpha = .8f), size.minDimension * .025f, Offset(cx, size.height * .52f))
    }
}

@Composable
private fun MetricAnalysisCard(metric: AnalysisMetric, points: List<AnalysisPoint>) {
    val latest = points.last()
    val first = points.first()
    val change = if (points.size > 1) latest.value - first.value else null
    var selectedIndex by remember(points) { mutableIntStateOf(points.lastIndex) }
    val selected = points.getOrNull(selectedIndex.coerceIn(points.indices)) ?: latest
    MetricChartCard {
        Text(metric.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${formatAnalysisValue(latest.value)} ${metric.unit}", style = MaterialTheme.typography.headlineMedium)
                if (change != null) {
                    val prefix = if (change > 0) "+" else ""
                    Text("Zmiana: $prefix${formatAnalysisValue(change)} ${metric.unit}", color = MaterialTheme.colorScheme.primary)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(formatAnalysisValue(latest.value), style = MaterialTheme.typography.headlineMedium)
                Text(metric.unit, modifier = Modifier.padding(bottom = 5.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                if (change != null) {
                    val prefix = if (change > 0) "+" else ""
                    Text("$prefix${formatAnalysisValue(change)} ${metric.unit}", modifier = Modifier.padding(bottom = 5.dp), color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (metric == AnalysisMetric.BMI) Text("Obliczone lokalnie z masy i wzrostu profilu", style = MaterialTheme.typography.bodySmall, color = BridgePalette.teal)
        Text("Wybrany punkt · ${formatAnalysisDate(selected.timestampMillis)} · ${formatAnalysisValue(selected.value)} ${metric.unit}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (points.size > 1) {
            Text("Min. ${formatAnalysisValue(points.minOf { it.value })} · maks. ${formatAnalysisValue(points.maxOf { it.value })}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Canvas(
                Modifier.fillMaxWidth().height(150.dp).pointerInput(points) {
                    detectTapGestures { tap ->
                        val inset = 10.dp.toPx()
                        val usableWidth = (size.width - inset * 2).coerceAtLeast(1f)
                        selectedIndex = (((tap.x - inset).coerceIn(0f, usableWidth) / usableWidth) * (points.lastIndex)).toInt()
                    }
                },
            ) {
                val left = 10.dp.toPx()
                val right = size.width - 10.dp.toPx()
                val top = 12.dp.toPx()
                val bottom = size.height - 12.dp.toPx()
                repeat(4) { index ->
                    val y = top + (bottom - top) * index / 3f
                    drawLine(BridgePalette.outline.copy(alpha = .55f), Offset(left, y), Offset(right, y), strokeWidth = 1.dp.toPx())
                }
                val min = points.minOf { it.value }
                val max = points.maxOf { it.value }
                val spread = (max - min).takeIf { it > 0.000001 } ?: 1.0
                val coordinates = points.mapIndexed { index, point ->
                    val x = left + (right - left) * index / (points.size - 1)
                    val y = bottom - ((point.value - min) / spread).toFloat() * (bottom - top)
                    Offset(x, y)
                }
                val line = Path().apply {
                    coordinates.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
                }
                val area = Path().apply {
                    moveTo(coordinates.first().x, bottom)
                    coordinates.forEach { lineTo(it.x, it.y) }
                    lineTo(coordinates.last().x, bottom)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(BridgePalette.cyan.copy(alpha = .32f), BridgePalette.cyan.copy(alpha = .015f)), top, bottom))
                drawPath(line, Brush.horizontalGradient(listOf(BridgePalette.blue, BridgePalette.cyanBright, BridgePalette.teal)), style = Stroke(width = 2.7.dp.toPx(), cap = StrokeCap.Round))
                val highlighted = coordinates[selectedIndex.coerceIn(coordinates.indices)]
                drawLine(BridgePalette.cyan.copy(alpha = .35f), Offset(highlighted.x, top), Offset(highlighted.x, bottom), strokeWidth = 1.dp.toPx())
                coordinates.forEachIndexed { index, point ->
                    drawCircle(if (index == selectedIndex) Color.White else BridgePalette.cyan, radius = if (index == selectedIndex) 5.dp.toPx() else 3.dp.toPx(), center = point)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatAnalysisDate(first.timestampMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatAnalysisDate(latest.timestampMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Text("Jeden zapisany pomiar — trend pojawi się po kolejnych odczytach.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun formatAnalysisValue(value: Double): String = String.format(Locale.forLanguageTag("pl-PL"), "%.1f", value)

private fun formatAnalysisDate(millis: Long): String = DateTimeFormatter
    .ofPattern("d MMM yyyy", Locale.forLanguageTag("pl-PL"))
    .withZone(ZoneId.systemDefault())
    .format(Instant.ofEpochMilli(millis))
