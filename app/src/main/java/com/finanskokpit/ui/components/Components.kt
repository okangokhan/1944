@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.finanskokpit.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.finanskokpit.core.money.Fmt
import com.finanskokpit.core.money.NumberParser
import com.finanskokpit.core.money.ParseResult
import com.finanskokpit.core.time.TrDate
import com.finanskokpit.ui.theme.K
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** Telefon gibi dar ekranlarda (genişlik < 600dp) true. */
val LocalCompact = staticCompositionLocalOf { false }

@Composable
fun isCompact(): Boolean = LocalCompact.current

@Composable
fun screenPadding(): Dp = if (LocalCompact.current) 12.dp else 24.dp

/**
 * Tablette tembel (Lazy) liste; telefonda tüm ekran tek bir kaydırılabilir sütun olduğu için düz sütun.
 * Telefonda en fazla [compactLimit] öğe çizilir.
 */
@Composable
fun <T> KList(
    data: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    compactLimit: Int = 300,
    itemContent: @Composable (T) -> Unit,
) {
    if (LocalCompact.current) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
            data.take(compactLimit).forEach { item ->
                androidx.compose.runtime.key(key(item)) { itemContent(item) }
            }
            if (data.size > compactLimit) {
                Text("… ve ${data.size - compactLimit} kayıt daha (filtreyi daraltın)", color = K.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
            items(data, key = key) { itemContent(it) }
        }
    }
}

/** Tablette yan yana iki sütun, telefonda alt alta. */
@Composable
fun AdaptiveColumns(
    leftWeight: Float,
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
) {
    if (LocalCompact.current) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            left()
            right()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(leftWeight), verticalArrangement = Arrangement.spacedBy(16.dp), content = left)
            Column(Modifier.weight(1f - leftWeight), verticalArrangement = Arrangement.spacedBy(16.dp), content = right)
        }
    }
}

/** Tablette tek satır, telefonda [compactColumns] sütunlu ızgara. Hücreler verilen Modifier'ı kullanmalı. */
@Composable
fun AdaptiveGrid(cells: List<@Composable (Modifier) -> Unit>, compactColumns: Int = 2) {
    if (LocalCompact.current) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cells.chunked(compactColumns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { cell -> cell(Modifier.weight(1f)) }
                    repeat(compactColumns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            cells.forEach { cell -> cell(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = K.Surface,
        border = BorderStroke(1.dp, K.Border),
    ) {
        Column(Modifier.padding(if (LocalCompact.current) 14.dp else 20.dp)) {
            if (title != null || trailing != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, color = K.Muted, modifier = Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                    trailing?.invoke(this)
                }
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(K.tint(color), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun ChangeBadge(bps: Long?, positiveIsGood: Boolean = true, previousIsZero: Boolean = false) {
    if (bps == null) {
        Badge(if (previousIsZero) "Yeni" else "—", K.Muted)
        return
    }
    val good = if (positiveIsGood) bps >= 0 else bps <= 0
    Badge(Fmt.percent(bps, signed = true), if (bps == 0L) K.Muted else if (good) K.Green else K.Red)
}

@Composable
fun KpiCard(
    title: String,
    value: Long,
    modifier: Modifier = Modifier,
    color: Color = K.Text,
    sub: (@Composable ColumnScope.() -> Unit)? = null,
) {
    BentoCard(modifier) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = K.Muted)
        Spacer(Modifier.height(8.dp))
        Text(
            Fmt.money(value),
            style = if (LocalCompact.current) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
            color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (sub != null) {
            Spacer(Modifier.height(8.dp))
            sub()
        }
    }
}

@Composable
fun LabelValue(label: String, value: String, valueColor: Color = K.Text, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = K.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = K.Text, modifier = modifier)
}

@Composable
fun EmptyText(text: String) {
    Text(text, color = K.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
}

@Composable
fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit, suffix: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Önceki ay", tint = K.Text)
        }
        Text(
            TrDate.month(month) + suffix,
            style = if (LocalCompact.current) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
            modifier = Modifier.widthIn(min = if (LocalCompact.current) 120.dp else 180.dp),
            maxLines = 1,
        )
        IconButton(onClick = { onChange(month.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Sonraki ay", tint = K.Text)
        }
    }
}

@Composable
fun DaySelector(day: LocalDate, onChange: (LocalDate) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(day.minusDays(1)) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Önceki gün", tint = K.Text)
        }
        DateField(label = null, date = day, onChange = onChange)
        IconButton(onClick = { onChange(day.plusDays(1)) }) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Sonraki gün", tint = K.Text)
        }
    }
}

private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcMillisToDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
fun DateField(
    label: String?,
    date: LocalDate?,
    onChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Tarih seçin",
    isError: Boolean = false,
) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { show = true },
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isError) K.Red else K.Border),
    ) {
        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = K.Muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        val text = (if (label != null) "$label: " else "") + (date?.let { TrDate.withDay(it) } ?: placeholder)
        Text(text, color = if (date == null) K.Muted else K.Text, maxLines = 1)
    }
    if (show) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (date ?: LocalDate.now()).toUtcMillis())
        DatePickerDialog(
            onDismissRequest = { show = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(it.utcMillisToDate()) }
                    show = false
                }) { Text("Tamam") }
            },
            dismissButton = { TextButton(onClick = { show = false }) { Text("İptal") } },
        ) {
            DatePicker(state = state)
        }
    }
}

/**
 * Tutar alanı. Yazılan metni değiştirmeden tutar; kaydederken NumberParser ile ayrıştırılır.
 */
@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String = "₺",
    kind: AmountKind = AmountKind.MONEY,
    allowZero: Boolean = false,
    allowNegative: Boolean = false,
    hint: String? = null,
) {
    val parsed = if (value.isBlank()) null else when (kind) {
        AmountKind.MONEY -> NumberParser.parseMoney(value, allowZero, allowNegative)
        AmountKind.QUANTITY -> NumberParser.parseQuantityMilli(value)
        AmountKind.RATE -> NumberParser.parseRateBps(value)
        AmountKind.INTEGER -> NumberParser.parseScaled(value, 0, 6, allowZero = true, dotIsDecimal = true)
    }
    val support: String? = when (parsed) {
        null -> hint
        is ParseResult.Error -> parsed.message
        is ParseResult.Ok -> when (kind) {
            AmountKind.MONEY -> Fmt.money(parsed.value)
            AmountKind.QUANTITY -> Fmt.quantity(parsed.value)
            AmountKind.RATE -> Fmt.rate(parsed.value.toInt())
            AmountKind.INTEGER -> null
        }.let { base -> if (hint != null && base != null) "$base · $hint" else base ?: hint }
    }
    OutlinedTextField(
        value = value,
        onValueChange = { new -> onValueChange(new.filter { it in '0'..'9' || it == ',' || it == '.' || (allowNegative && it == '-') }) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (kind == AmountKind.INTEGER) KeyboardType.Number else KeyboardType.Decimal),
        suffix = if (suffix.isNotEmpty()) {
            { Text(suffix, color = K.Muted) }
        } else null,
        isError = parsed is ParseResult.Error,
        supportingText = if (support != null) {
            { Text(support, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else null,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    )
}

enum class AmountKind { MONEY, QUANTITY, RATE, INTEGER }

@Composable
fun KTextField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    )
}

@Composable
fun <T> Dropdown(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Seçin",
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, K.Border),
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = K.Muted)
                Text(
                    selected?.let(optionLabel) ?: placeholder,
                    color = if (selected == null) K.Muted else K.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Outlined.ArrowDropDown, contentDescription = null, tint = K.Muted)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(optionLabel(opt)) }, onClick = {
                    onSelect(opt)
                    expanded = false
                })
            }
        }
    }
}

@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
fun KChip(text: String, selected: Boolean, onClick: () -> Unit, color: Color = K.Indigo) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = K.tint(color),
            selectedLabelColor = color,
            labelColor = K.Muted,
        ),
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String = "Onayla", danger: Boolean = false, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text(confirm, color = if (danger) K.Red else K.Indigo) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
        containerColor = K.Surface,
    )
}

/** Geniş form diyalogu. */
@Composable
fun FormDialog(
    title: String,
    onDismiss: () -> Unit,
    width: Dp = 640.dp,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = K.Surface,
            border = BorderStroke(1.dp, K.Border),
            modifier = Modifier.widthIn(max = width).fillMaxWidth(0.96f).heightIn(max = 760.dp),
        ) {
            Column(Modifier.padding(if (LocalCompact.current) 16.dp else 24.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    content()
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(10.dp),
        color = color,
        trackColor = K.Raised,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
fun ClickableRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(K.Border))
}

// ---------------------------------------------------------------- Grafikler

data class BarSeries(val name: String, val color: Color, val values: List<Long>)

@Composable
fun Legend(items: List<Pair<String, Color>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items.forEach { (name, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp)))
                Spacer(Modifier.width(6.dp))
                Text(name, color = K.Muted, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun GroupedBarChart(labels: List<String>, series: List<BarSeries>, modifier: Modifier = Modifier, height: Dp = 180.dp) {
    val all = series.flatMap { it.values }
    val maxV = (all.maxOrNull() ?: 0L).coerceAtLeast(0L)
    val minV = (all.minOrNull() ?: 0L).coerceAtMost(0L)
    val range = (maxV - minV).coerceAtLeast(1L).toFloat()
    Column(modifier) {
        Legend(series.map { it.name to it.color })
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val groups = labels.size.coerceAtLeast(1)
            val groupW = size.width / groups
            val barW = (groupW * 0.8f) / series.size.coerceAtLeast(1)
            val zeroY = size.height * (maxV.toFloat() / range)
            drawLine(K.Border, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 1.5f)
            for (g in 0 until groups) {
                series.forEachIndexed { si, s ->
                    val v = s.values.getOrNull(g) ?: 0L
                    val h = size.height * (kotlin.math.abs(v).toFloat() / range)
                    val x = g * groupW + groupW * 0.1f + si * barW
                    val top = if (v >= 0) zeroY - h else zeroY
                    drawRoundRect(
                        color = s.color,
                        topLeft = Offset(x + 1f, top),
                        size = Size((barW - 2f).coerceAtLeast(1f), h.coerceAtLeast(if (v != 0L) 2f else 0f)),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { Text(it, color = K.Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

@Composable
fun LineChart(
    primary: List<Long>,
    secondary: List<Long>?,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    primaryColor: Color = K.Indigo,
    secondaryColor: Color = K.Violet,
    threshold: Long? = null,
) {
    val all = primary + (secondary ?: emptyList()) + listOf(0L) + listOfNotNull(threshold)
    val maxV = all.maxOrNull() ?: 0L
    val minV = all.minOrNull() ?: 0L
    val range = (maxV - minV).coerceAtLeast(1L).toFloat()
    Canvas(modifier.fillMaxWidth().height(height)) {
        fun y(v: Long) = size.height * ((maxV - v).toFloat() / range)
        val n = primary.size
        if (n == 0) return@Canvas
        fun x(i: Int) = if (n == 1) size.width / 2 else size.width * i / (n - 1)
        drawLine(K.Muted.copy(alpha = 0.5f), Offset(0f, y(0)), Offset(size.width, y(0)), strokeWidth = 1.5f)
        if (threshold != null && threshold != 0L) {
            drawLine(K.Amber.copy(alpha = 0.6f), Offset(0f, y(threshold)), Offset(size.width, y(threshold)), strokeWidth = 1.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
        }
        if (secondary != null && secondary.size == n) {
            val p2 = Path()
            secondary.forEachIndexed { i, v -> if (i == 0) p2.moveTo(x(i), y(v)) else p2.lineTo(x(i), y(v)) }
            drawPath(p2, secondaryColor, style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))))
        }
        val p = Path()
        primary.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
        drawPath(p, primaryColor, style = Stroke(width = 4f))
        primary.forEachIndexed { i, v ->
            drawCircle(if (v < 0) K.Red else primaryColor, radius = 5f, center = Offset(x(i), y(v)))
        }
    }
}

@Composable
fun HBar(label: String, value: String, fraction: Float, color: Color) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = K.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(value, color = K.Text, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).background(K.Raised, RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).background(color, RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
fun OutlinedBox(modifier: Modifier = Modifier, color: Color = K.Border, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.border(1.dp, color, RoundedCornerShape(12.dp)).padding(12.dp), content = content)
}
