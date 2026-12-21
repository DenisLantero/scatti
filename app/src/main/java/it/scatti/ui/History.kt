package it.scatti.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.scatti.core.WorkoutRecord
import it.scatti.core.formatTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("dd/MM", Locale.ITALIAN)
private val longDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALIAN)

@Composable
internal fun HistoryScreen(
    records: List<WorkoutRecord>,
    onOpen: (WorkoutRecord) -> Unit,
    onBack: () -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val history = remember(records, zone) { workoutHistory(records, zone) }
    var all by rememberSaveable { mutableStateOf(false) }
    val programScroll = rememberLazyListState()
    val allScroll = rememberLazyListState()
    var customExpanded by rememberSaveable { mutableStateOf(false) }
    val scroll = if (all) allScroll else programScroll
    LaunchedEffect(records.isEmpty(), scroll) {
        if (records.isEmpty()) scroll.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Storico", onBack)
        HistoryTabs(all) { all = it }
        LazyColumn(
            Modifier.fillMaxWidth().padding(horizontal = PagePadding),
            state = scroll,
        ) {
            if (records.isEmpty()) {
                item("empty") {
                    SectionTitle("Ancora nessuna serie", Modifier.padding(top = 18.dp))
                    Text(
                        "Dopo il primo allenamento troverai qui i tempi e la mappa degli scatti.",
                        Modifier.padding(top = 6.dp, bottom = 12.dp),
                        fontSize = 15.sp, lineHeight = 21.sp, color = Muted,
                    )
                }
            }
            if (all) {
                items(history.latestFirst, key = { it.startedAtMs }) { record ->
                    HistoryRow(record) { onOpen(record) }
                }
            } else {
                if (records.isNotEmpty()) {
                    item("instructions") {
                        Text(
                            "Tocca un giorno per rivedere tempi e mappa.",
                            Modifier.padding(top = 15.dp, bottom = 3.dp),
                            color = Muted, fontSize = 15.sp, lineHeight = 20.sp,
                        )
                    }
                }
                items(history.weeks, key = { "week-${it.number}" }) { week ->
                    WeekBlock(week, onOpen)
                    HorizontalDivider()
                }
                if (history.custom.isNotEmpty()) {
                    item("custom") {
                        ExpandAction(
                            "Serie personalizzate · ${history.custom.size}",
                            expanded = customExpanded,
                            onClick = { customExpanded = !customExpanded },
                        )
                    }
                    if (customExpanded) {
                        items(history.custom, key = { "custom-${it.startedAtMs}" }) { record ->
                            HistoryRow(record) { onOpen(record) }
                        }
                    }
                }
                if (records.isNotEmpty()) {
                    item("grouping") {
                        Text(
                            "Per ogni distanza, le serie della stessa data contano come un solo giorno.",
                            Modifier.padding(top = 14.dp), color = Muted, fontSize = 14.sp, lineHeight = 19.sp,
                        )
                    }
                }
            }
            if (records.isEmpty()) {
                item("choose") {
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton("Scegli una serie", onBack)
                }
            }
            item("bottom") { Spacer(Modifier.height(22.dp)) }
        }
    }
}

@Composable
private fun HistoryTabs(all: Boolean, onSelect: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PagePadding)
            .clip(RoundedCornerShape(17.dp)).background(Pale)
            .selectableGroup().padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (isList in listOf(false, true)) {
            val selected = all == isList
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) Ink else Pale)
                    .selectable(selected, role = Role.Tab) { onSelect(isList) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BasicText(
                    if (isList) "Tutte le serie" else "Programma",
                    Modifier.fillMaxWidth(),
                    style = NumberStyle.copy(
                        color = if (selected) Lime else Ink, textAlign = TextAlign.Center,
                        letterSpacing = 0.sp,
                    ),
                    maxLines = 1, autoSize = TextAutoSize.StepBased(10.sp, 16.sp, 0.5.sp),
                )
            }
        }
    }
}

@Composable
private fun WeekBlock(week: TrainingWeek, onOpen: (WorkoutRecord) -> Unit) {
    var extraExpanded by rememberSaveable { mutableStateOf(false) }
    var expandedDay by rememberSaveable { mutableStateOf<String?>(null) }
    var reveal by remember { mutableStateOf(false) }
    val extras = week.days.size - DAYS_PER_WEEK
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
        FlowRow(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionTitle("Settimana ${week.number}", Modifier.semantics { heading() })
            Text(
                "${week.distanceM} m",
                Modifier.align(Alignment.CenterVertically),
                style = NumberStyle, color = Muted, fontSize = 18.sp,
            )
        }
        val count = if (extraExpanded) maxOf(DAYS_PER_WEEK, week.days.size) else DAYS_PER_WEEK
        fun dayKey(number: Int) = week.days.getOrNull(number - 1)?.date?.toString() ?: "empty-$number"
        val selected = if (expandedDay == null) null else (1..count).firstOrNull { dayKey(it) == expandedDay }
        for (start in 0 until count step DAYS_PER_WEEK) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = if (start == 0) 0.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                for (offset in 0 until DAYS_PER_WEEK) {
                    val number = start + offset + 1
                    if (number > count) {
                        Spacer(Modifier.weight(1f))
                        continue
                    }
                    val day = week.days.getOrNull(number - 1)
                    DayButton(
                        week = week.number, number = number, day = day,
                        selected = selected == number, modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        val only = day?.sessions?.singleOrNull()
                        if (only != null) {
                            onOpen(only)
                        } else {
                            expandedDay = if (selected == number) null else dayKey(number)
                            reveal = expandedDay != null
                        }
                    }
                }
            }
            if (selected != null && selected in (start + 1)..(start + DAYS_PER_WEEK)) {
                val day = week.days.getOrNull(selected - 1)
                val details = remember { BringIntoViewRequester() }
                if (reveal) {
                    LaunchedEffect(selected) {
                        details.bringIntoView()
                        reveal = false
                    }
                }
                if (day == null) {
                    Text(
                        "Giorno $selected · Nessuna serie da ${week.distanceM} m registrata.",
                        Modifier.bringIntoViewRequester(details).padding(top = 13.dp),
                        color = Muted, fontSize = 15.sp, lineHeight = 20.sp,
                    )
                } else {
                    Text(
                        "Giorno $selected · ${day.sessions.size} serie",
                        Modifier.bringIntoViewRequester(details).padding(top = 16.dp),
                        fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    )
                    day.sessions.forEach { record -> HistoryRow(record) { onOpen(record) } }
                }
            }
        }
        if (extras > 0) {
            ExpandAction(
                if (extraExpanded) "Nascondi giorni extra" else "Giorni extra · $extras",
                expanded = extraExpanded,
                onClick = {
                    extraExpanded = !extraExpanded
                    if (selected != null && selected > DAYS_PER_WEEK) expandedDay = null
                },
            )
        }
    }
}

@Composable
private fun DayButton(
    week: Int,
    number: Int,
    day: TrainingDay?,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val color = when {
        selected -> Lime
        day != null -> Ink
        else -> Paper
    }
    val date = day?.date
    val summary = if (day == null) {
        "Nessuna serie"
    } else {
        val count = if (day.sessions.size == 1) "Una serie" else "${day.sessions.size} serie"
        "${longDate.format(date)}, $count"
    }
    Column(
        modifier
            .clip(shape).background(color)
            .then(if (day == null && !selected) Modifier.border(1.dp, Rule, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "Settimana $week, giorno $number"
                stateDescription = summary
                this.selected = selected
            }
            .heightIn(min = 72.dp)
            .padding(horizontal = 2.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val filled = day != null && !selected
        BasicText(
            number.toString(),
            Modifier.fillMaxWidth(),
            style = NumberStyle.copy(
                color = if (filled) Lime else Ink,
                fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
            ),
            maxLines = 1, autoSize = TextAutoSize.StepBased(12.sp, 24.sp),
        )
        Spacer(Modifier.height(2.dp))
        BasicText(
            if (date != null) shortDate.format(date) else "—",
            Modifier.fillMaxWidth(),
            style = NumberStyle.copy(
                color = if (filled) Paper else Muted, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center, letterSpacing = 0.sp,
            ),
            maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 13.sp),
        )
    }
}

@Composable
private fun ExpandAction(label: String, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            color = Ink, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
        )
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
    }
}

@Composable
private fun HistoryRow(record: WorkoutRecord, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Apri riepilogo", onClick = onOpen)
            .padding(vertical = 16.dp),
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
