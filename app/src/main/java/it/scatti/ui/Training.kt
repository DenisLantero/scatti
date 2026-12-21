package it.scatti.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import it.scatti.core.WorkoutConfig

@Composable
internal fun TrainingScreen(
    config: WorkoutConfig,
    audioWarning: String?,
    onSelect: (WorkoutConfig) -> Unit,
    onEdit: () -> Unit,
    onHistory: () -> Unit,
    onPlay: () -> Unit,
    onMap: () -> Unit,
    onStart: () -> Unit,
) {
    var showLegend by rememberSaveable { mutableStateOf(false) }
    TrainingPage(
        footer = { PrimaryButton("Avvia serie", onStart, Icons.Default.PlayArrow) },
        extra = {
            audioWarning?.let {
                WarningLabel(it, Modifier.fillMaxWidth().padding(bottom = 10.dp))
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "10 s prima del via",
                    Modifier.align(Alignment.CenterVertically),
                    color = Muted,
                    fontSize = 15.sp,
                )
                TextButton(onClick = {
                    showLegend = true
                    onPlay()
                }) {
                    SpeakerIcon()
                    Spacer(Modifier.width(8.dp))
                    Text("Prova bip", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (showLegend) {
                val requester = remember { BringIntoViewRequester() }
                LaunchedEffect(Unit) { requester.bringIntoView() }
                Row(Modifier.fillMaxWidth().bringIntoViewRequester(requester)) {
                    Text(
                        "Dopo il conto alla rovescia e il via, due bip lunghi e una doppia vibrazione indicano l’arrivo. " +
                            "A fine serie senti toni ascendenti e tre vibrazioni. I toni discendenti segnalano la perdita del GPS.",
                        Modifier.weight(1f).padding(bottom = 12.dp, top = 5.dp),
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        color = Muted,
                    )
                    IconButton(onClick = { showLegend = false }) {
                        Icon(Icons.Default.Close, "Nascondi legenda", Modifier.size(20.dp))
                    }
                }
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 78.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandMark(Modifier.size(35.dp))
            Spacer(Modifier.width(7.dp))
            BasicText(
                "Scatti",
                Modifier.weight(1f).semantics { heading() },
                style = NumberStyle.copy(
                    color = Ink, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
                    letterSpacing = (-0.028).em,
                ),
                autoSize = TextAutoSize.StepBased(14.sp, 32.sp, 1.sp),
                maxLines = 1,
            )
            TextButton(onClick = onHistory) {
                HistoryIcon()
                Spacer(Modifier.width(7.dp))
                Text("Storico", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        WorkoutBanner(config)
        MapAction(
            title = "Mappa dello scatto",
            note = "Direzione e arrivo su OpenStreetMap",
            onClick = onMap,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionTitle("Programma", Modifier.align(Alignment.CenterVertically))
            TextButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("Personalizza", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(Modifier.selectableGroup()) {
            WorkoutConfig.presets.forEachIndexed { index, preset ->
                if (index > 0) HorizontalDivider()
                PresetRow("Settimana ${index + 1}", preset, config == preset) { onSelect(preset) }
            }
        }
    }
}

@Composable
private fun WorkoutBanner(config: WorkoutConfig) {
    val index = WorkoutConfig.presets.indexOf(config)
    TrackPanel {
        Column(
            Modifier.fillMaxWidth(0.65f)
                .padding(start = 21.dp, top = 23.dp, bottom = 25.dp),
        ) {
            Kicker(if (index < 0) "Personalizzata" else "Settimana ${index + 1}", Lime)
            BasicText(
                text = buildAnnotatedString {
                    append(config.distanceM.toString())
                    withStyle(SpanStyle(fontSize = 0.53.em, letterSpacing = 0.sp)) { append(" m") }
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                style = NumberStyle.copy(
                    color = Paper,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.045).em,
                ),
                autoSize = TextAutoSize.StepBased(15.sp, 79.sp, 1.sp),
                maxLines = 1,
            )
            val count = if (config.repetitions == 1) "1 scatto" else "${config.repetitions} scatti"
            val rest = if (config.repetitions == 1) "" else " · ${config.recoverySec}\u00a0s di recupero"
            Text(
                count + rest,
                color = Paper,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun PresetRow(
    title: String,
    config: WorkoutConfig,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected, onClick = onSelect, role = Role.RadioButton)
            .heightIn(min = 65.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                modifier = Modifier.size(26.dp).background(Ink, CircleShape).padding(4.dp),
                tint = Lime,
            )
        } else {
            Spacer(Modifier.size(26.dp).border(1.5.dp, Muted, CircleShape))
        }
        Spacer(Modifier.width(14.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                title,
                Modifier.padding(end = 6.dp),
                fontSize = 17.sp,
                lineHeight = 23.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
            Text(
                "${config.repetitions} × ${config.distanceM} m",
                color = if (selected) Ink else Muted,
                style = NumberStyle,
                fontSize = 17.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun HistoryIcon() {
    Canvas(Modifier.size(21.dp)) {
        val d = size.minDimension
        val pen = Stroke(d * 0.09f, cap = StrokeCap.Round)
        drawArc(
            Ink, -165f, 308f, useCenter = false,
            topLeft = Offset(d * 0.12f, d * 0.10f),
            size = Size(d * 0.8f, d * 0.8f),
            style = pen,
        )
        drawPath(
            Path().apply {
                moveTo(d * 0.025f, d * 0.19f)
                lineTo(d * 0.12f, d * 0.43f)
                lineTo(d * 0.33f, d * 0.31f)
                moveTo(d * 0.53f, d * 0.28f)
                lineTo(d * 0.53f, d * 0.51f)
                lineTo(d * 0.68f, d * 0.59f)
            },
            Ink, style = pen,
        )
    }
}

@Composable
private fun SpeakerIcon() {
    Canvas(Modifier.size(22.dp)) {
        val d = size.minDimension
        drawPath(
            Path().apply {
                moveTo(d * 0.06f, d * 0.34f)
                lineTo(d * 0.27f, d * 0.34f)
                lineTo(d * 0.52f, d * 0.13f)
                lineTo(d * 0.52f, d * 0.87f)
                lineTo(d * 0.27f, d * 0.66f)
                lineTo(d * 0.06f, d * 0.66f)
                close()
            },
            Ink,
        )
        for (r in listOf(0.24f, 0.43f)) {
            drawArc(
                Ink, -45f, 90f, useCenter = false,
                topLeft = Offset(d * (0.50f - r), d * (0.50f - r)),
                size = Size(2 * r * d, 2 * r * d),
                style = Stroke(d * 0.078f, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
internal fun CustomizeScreen(
    config: WorkoutConfig,
    onBack: () -> Unit,
    onApply: (WorkoutConfig) -> Unit,
) {
    var distance by rememberSaveable { mutableStateOf(config.distanceM.toString()) }
    var repetitions by rememberSaveable { mutableStateOf(config.repetitions.toString()) }
    var recovery by rememberSaveable { mutableStateOf(config.recoverySec.toString()) }
    val valid = distance.inRange(10..5000) && repetitions.inRange(1..50) && recovery.inRange(10..900)
    val focusManager = LocalFocusManager.current
    val submit = {
        if (valid) {
            focusManager.clearFocus()
            onApply(WorkoutConfig(distance.toInt(), repetitions.toInt(), recovery.toInt()))
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar("Personalizza", onBack)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            NumberField("Distanza", "m", distance, 10..5000, { distance = it })
            NumberField("Numero di scatti", "", repetitions, 1..50, { repetitions = it })
            NumberField("Recupero", "s", recovery, 10..900, { recovery = it }, submit)
            Text(
                if (repetitions.toIntOrNull() == 1) "Per uno scatto singolo il recupero non serve."
                else "Il recupero include i 10 secondi del conto alla rovescia.",
                color = Muted, fontSize = 16.sp, lineHeight = 22.sp,
            )
            Spacer(Modifier.height(6.dp))
            PrimaryButton("Applica", submit, Icons.Default.Check, enabled = valid)
        }
    }
}

private fun String.inRange(range: IntRange): Boolean = toIntOrNull()?.let { it in range } == true

@Composable
private fun NumberField(
    label: String,
    unit: String,
    value: String,
    range: IntRange,
    onChange: (String) -> Unit,
    submit: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            if (input.length <= 8 && input.all { it in '0'..'9' }) onChange(input)
        },
        singleLine = true,
        label = { Text(label) },
        suffix = { Text(unit) },
        textStyle = NumberStyle.copy(fontSize = 24.sp),
        isError = !value.inRange(range),
        supportingText = { Text("Da ${range.first} a ${range.last} $unit".trim()) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = if (submit != null) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(onDone = { submit?.invoke() }),
    )
}
