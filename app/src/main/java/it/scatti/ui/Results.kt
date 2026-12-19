package it.scatti.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.scatti.core.SprintResult
import it.scatti.core.WorkoutRecord
import it.scatti.core.formatTime
import it.scatti.map.SprintMap
import kotlin.math.roundToLong
import kotlinx.coroutines.launch

@Composable
internal fun HistoryScreen(
    records: List<WorkoutRecord>,
    scroll: LazyListState,
    onOpen: (WorkoutRecord) -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Storico", onBack)
        if (records.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = PagePadding, vertical = 16.dp),
            ) {
                TrackPanel {
                    Column(Modifier.fillMaxWidth(0.65f).padding(start = 20.dp, top = 26.dp, bottom = 26.dp)) {
                        BrandMark(Modifier.size(35.dp), Lime)
                        Text(
                            "Ancora nessuna serie",
                            Modifier.padding(top = 12.dp),
                            color = Paper, fontSize = 25.sp, lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Text(
                    "Dopo il primo allenamento ritroverai qui i tempi e la mappa degli scatti.",
                    Modifier.padding(vertical = 22.dp),
                    fontSize = 17.sp, lineHeight = 24.sp, color = Muted,
                )
                PrimaryButton("Scegli una serie", onBack)
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = PagePadding), state = scroll) {
                items(records, key = { it.startedAtMs }) { record ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(role = Role.Button, onClickLabel = "Apri riepilogo") { onOpen(record) }
                            .padding(vertical = 19.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            RecordTitle(record)
                            record.reliable.minOfOrNull { it.elapsedMs }?.let {
                                Text(
                                    "Migliore · ${formatTime(it)}",
                                    Modifier.padding(top = 7.dp),
                                    fontSize = 15.sp, color = Good, fontWeight = FontWeight.Medium,
                                )
                            } ?: Text("GPS debole", color = Amber, fontSize = 15.sp)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(26.dp))
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun RecordTitle(record: WorkoutRecord) {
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
    onDelete: () -> Unit,
) {
    var selected by rememberSaveable(record.startedAtMs) { mutableStateOf<Int?>(null) }
    var confirming by rememberSaveable { mutableStateOf(false) }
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
                    "Le tracce restano sul telefono. OpenStreetMap riceve la zona visualizzata. Il testo condiviso include i tempi senza coordinate.",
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
