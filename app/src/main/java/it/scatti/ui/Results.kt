package it.scatti.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import it.scatti.core.SprintResult
import it.scatti.core.WorkoutRecord
import it.scatti.core.formatTime
import it.scatti.map.SprintMap
import kotlin.math.roundToLong
import kotlinx.coroutines.launch

@Composable
internal fun RecordTitle(record: WorkoutRecord) {
    val config = record.config
    Text(workoutDate(record.startedAtMs), fontSize = 15.sp, color = Muted)
    SectionTitle(
        "${config.repetitions} × ${config.distanceM} m" +
            if (config.repetitions > 1) " · Rec. ${config.recoverySec} s" else "",
        Modifier.padding(top = 3.dp),
    )
    if (!record.complete) {
        Text(
            "Serie parziale · ${record.results.size} di ${config.repetitions}",
            Modifier.padding(top = 5.dp),
            fontSize = 15.sp,
            color = Muted, fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun ResultsScreen(
    record: WorkoutRecord,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onShareImage: () -> Unit,
    onDelete: () -> Unit,
) {
    var selected by rememberSaveable(record.startedAtMs) { mutableStateOf<Int?>(null) }
    var confirming by rememberSaveable(record.startedAtMs) { mutableStateOf(false) }
    var confirmImage by rememberSaveable(record.startedAtMs) { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reliable = remember(record) { record.reliable }
    val best = reliable.minOfOrNull { it.elapsedMs }
    val mean = if (reliable.isEmpty()) null else reliable.map { it.elapsedMs }.average().roundToLong()

    val compact = LocalWindowInfo.current.containerSize.height < with(LocalDensity.current) { 460.dp.roundToPx() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Riepilogo", onBack) {
            if (compact) {
                TextButton(onClick = onShare) {
                    Icon(Icons.Default.Share, null, Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Condividi tempi", fontWeight = FontWeight.Bold)
                }
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = PagePadding),
        ) {
            item {
                RecordTitle(record)
                Spacer(Modifier.height(16.dp))
            }
            item {
                SprintMap(
                    results = record.results,
                    selectedNumber = selected,
                    onSelect = { selected = it },
                    modifier = Modifier.fillMaxWidth().height(if (compact) 170.dp else 238.dp),
                )
                if (selected != null) {
                    TextButton(onClick = { selected = null }) { Text("Mostra tutti gli scatti") }
                }
            }
            item {
                OutlinedButton(
                    onClick = { confirmImage = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(17.dp),
                ) {
                    ImageIcon()
                    Spacer(Modifier.width(10.dp))
                    Text("Condividi immagine", fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                }
            }
            item {
                if (best != null && mean != null) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(30.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SummaryTime("Migliore", best)
                        SummaryTime("Media", mean)
                    }
                } else {
                    Spacer(Modifier.height(16.dp))
                }
                if (reliable.size < record.results.size) {
                    val copy = if (best == null) "GPS debole in tutti gli scatti. I tempi sono incerti."
                    else "Media e migliore escludono gli scatti con GPS debole."
                    WarningLabel(copy, Modifier.padding(bottom = 14.dp))
                }
                HorizontalDivider()
                SectionTitle("Tempi stimati", Modifier.padding(top = 17.dp, bottom = 8.dp))
            }
            items(record.results, key = { it.number }) { sprint ->
                SprintRow(sprint, selected == sprint.number) {
                    selected = if (selected == sprint.number) null else sprint.number
                    scope.launch { list.animateScrollToItem(1) }
                }
            }
            item {
                Text(
                    "OpenStreetMap riceve la zona visualizzata. Condividi i tempi per inviare solo testo, senza mappa né coordinate.",
                    Modifier.padding(top = 15.dp, bottom = 10.dp),
                    fontSize = 14.sp, lineHeight = 19.sp, color = Muted,
                )
                TextButton(
                    onClick = { confirming = true },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                ) {
                    Icon(Icons.Default.Delete, null, Modifier.size(20.dp), tint = Danger)
                    Spacer(Modifier.width(6.dp))
                    Text("Elimina serie", color = Danger, fontSize = 16.sp)
                }
            }
        }
        if (!compact) {
            Column(Modifier.fillMaxWidth().padding(horizontal = PagePadding).padding(top = 10.dp, bottom = 16.dp)) {
                PrimaryButton("Condividi tempi", onShare, Icons.Default.Share)
            }
        }
    }
    if (confirmImage) {
        AlertDialog(
            onDismissRequest = { confirmImage = false },
            modifier = Modifier.padding(horizontal = 18.dp).widthIn(max = 490.dp).fillMaxWidth(),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (!compact) {
                        SectionTitle(
                            "Condividere la mappa?",
                            Modifier.padding(bottom = 12.dp).semantics { heading() },
                        )
                    }
                    Text(
                        "L’immagine mostra la zona, le tracce e i tempi di tutti gli scatti della serie.",
                        color = Ink, fontSize = 16.sp, lineHeight = 21.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmImage = false
                    onShareImage()
                }) { Text("Continua") }
            },
            dismissButton = {
                TextButton(onClick = { confirmImage = false }) { Text("Annulla") }
            },
        )
    }
    if (confirming) {
        ConfirmAction(
            title = "Eliminare la serie?",
            message = "L’eliminazione rimuove dal telefono tutti i tempi e le tracce di questa serie.",
            action = "Elimina",
            onConfirm = {
                confirming = false
                onDelete()
            },
            onCancel = { confirming = false },
        )
    }
}

@Composable
private fun ImageIcon() {
    Canvas(Modifier.size(24.dp)) {
        val d = size.minDimension
        val pen = Stroke(d * 0.075f, join = StrokeJoin.Round)
        drawRoundRect(
            Ink, Offset(d * 0.06f, d * 0.13f), Size(d * 0.88f, d * 0.74f),
            CornerRadius(d * 0.12f), style = pen,
        )
        drawCircle(Ink, d * 0.08f, Offset(d * 0.3f, d * 0.38f))
        val peaks = Path().apply {
            moveTo(d * 0.08f, d * 0.76f)
            lineTo(d * 0.31f, d * 0.56f)
            lineTo(d * 0.43f, d * 0.68f)
            lineTo(d * 0.68f, d * 0.4f)
            lineTo(d * 0.94f, d * 0.69f)
        }
        drawPath(peaks, Ink, style = pen)
    }
}

@Composable
private fun SummaryTime(label: String, timeMs: Long) {
    Column {
        Kicker(label)
        Text(
            formatTime(timeMs),
            style = NumberStyle,
            color = Ink, fontSize = 27.sp,
        )
    }
}

@Composable
private fun SprintRow(result: SprintResult, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (selected) Selected else Paper)
            .semantics { this.selected = selected }
            .clickable(
                role = Role.Button,
                onClickLabel = if (selected) "Mostra tutti gli scatti" else "Mostra sulla mappa",
                onClick = onSelect,
            )
            .heightIn(min = 60.dp)
            .padding(vertical = 10.dp, horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Column(Modifier.padding(end = 7.dp).align(Alignment.CenterVertically)) {
                Text("Scatto ${result.number}", fontSize = 17.sp, lineHeight = 22.sp)
                if (result.weakGps) {
                    Text(
                        "GPS debole",
                        color = Amber, fontSize = 14.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Text(
                formatTime(result.elapsedMs),
                Modifier.align(Alignment.CenterVertically),
                style = NumberStyle,
                color = Ink, fontSize = 20.sp,
            )
        }
        Spacer(Modifier.width(5.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
    }
    if (!selected) HorizontalDivider(color = Rule)
}
