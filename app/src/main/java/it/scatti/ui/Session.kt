package it.scatti.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import it.scatti.AppActions
import it.scatti.AppState
import it.scatti.GpsStatus
import it.scatti.LocationIssue
import it.scatti.core.Phase
import it.scatti.core.SessionState
import it.scatti.core.Signal
import it.scatti.core.SprintResult
import it.scatti.core.formatTime

@Composable
internal fun SessionScreen(state: AppState, actions: AppActions) {
    val session = state.session ?: return
    var confirming by rememberSaveable { mutableStateOf(false) }
    val count = session.results.size
    val isPaused = session.phase == Phase.PAUSED
    val active = !isPaused && session.phase != Phase.FINISHED
    val showMap = active && state.mapEnabled

    // A GPS pause must open at the warning, even after scrolling down to the map.
    key(isPaused) {
        TrainingPage(
            footer = {
                if (isPaused) {
                    PrimaryButton("Riprendi", actions::resume, Icons.Default.PlayArrow)
                } else {
                    PrimaryButton("Pausa", actions::pause, enabled = active) {
                        Row {
                            repeat(2) { index ->
                                if (index > 0) Spacer(Modifier.width(5.dp))
                                Box(Modifier.size(6.dp, 21.dp).background(Ink, RoundedCornerShape(1.dp)))
                            }
                        }
                    }
                }
                TextButton(
                    onClick = { confirming = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                ) {
                    Text("Termina serie", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            mapPanel = if (showMap) {
                {
                    LiveMapPanel(state, actions)
                    session.results.lastOrNull()?.let { PreviousResult(it) }
                }
            } else null,
        ) {
            SessionHeader(session)
            when {
                isPaused && (session.pausedForGps || state.gps.timedOut || state.gps.issue != null) ->
                    GpsPause(state.gps, session.currentRep, actions::locationSettings)
                session.phase == Phase.SEEKING -> GpsReadout(state.gps, Modifier.fillMaxWidth())
                else -> ClockPanel(session, compact = showMap)
            }
            if (active && !showMap) {
                MapAction(
                    title = "Mostra mappa",
                    note = "OpenStreetMap riceve la zona richiesta.",
                    onClick = { actions.showLiveMap(true) },
                )
            }
            if (!showMap) session.results.lastOrNull()?.let { PreviousResult(it) }
        }
    }

    if (confirming) {
        ConfirmAction(
            title = "Terminare la serie?",
            message = when (count) {
                0 -> "Non hai ancora concluso uno scatto. La serie non verrà salvata."
                1 -> "Lo storico conserverà lo scatto concluso."
                else -> "Lo storico conserverà i $count scatti conclusi."
            },
            action = "Termina",
            onConfirm = {
                confirming = false
                actions.finishSession()
            },
            onCancel = { confirming = false },
        )
    }
}

@Composable
private fun SessionHeader(session: SessionState) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 17.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandMark(Modifier.size(28.dp))
            Spacer(Modifier.width(9.dp))
            SectionTitle("Scatto ${session.currentRep} di ${session.config.repetitions}")
        }
        if (session.phase == Phase.SEEKING || session.phase == Phase.PAUSED) {
            Text(
                "${session.config.distanceM} m",
                Modifier.align(Alignment.CenterVertically),
                style = NumberStyle, color = Muted, fontSize = 17.sp,
            )
        } else {
            SignalLabel(session.signal, Modifier.align(Alignment.CenterVertically))
        }
    }
}

@Composable
private fun PreviousResult(result: SprintResult) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 17.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "Ultimo scatto · n. ${result.number}",
            Modifier.align(Alignment.CenterVertically),
            color = Muted, fontSize = 16.sp, lineHeight = 22.sp,
        )
        Text(formatTime(result.elapsedMs), style = NumberStyle, color = Ink, fontSize = 22.sp)
    }
    if (result.weakGps) WarningLabel("GPS debole · Tempo incerto")
}

@Composable
private fun GpsPause(gps: GpsStatus, rep: Int, onSettings: () -> Unit) {
    val (title, reason) = when (gps.issue) {
        LocationIssue.DISABLED -> "GPS disattivato" to "Attiva la posizione nelle impostazioni."
        LocationIssue.PERMISSION -> "Manca il permesso" to "Consenti a Scatti di usare la posizione precisa."
        LocationIssue.UNAVAILABLE -> "GPS non disponibile" to "Controlla le impostazioni di posizione."
        null -> if (gps.timedOut) {
            "GPS non pronto" to "Dopo ${gps.waitedSec} s manca una posizione precisa. Esci all’aperto."
        } else {
            "GPS perso" to "Lo scatto $rep resta da fare. Spostati in una zona aperta."
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(WarningBackground)
            .padding(horizontal = 18.dp, vertical = 17.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(title, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, color = Amber)
        Text(
            "$reason Premi Riprendi per avere 10 s prima del via.",
            Modifier.padding(top = 7.dp),
            color = Ink, fontSize = 16.sp, lineHeight = 22.sp,
        )
    }
    TextButton(onClick = onSettings) { Text("Impostazioni posizione") }
}

@Composable
private fun LiveMapPanel(state: AppState, actions: AppActions) {
    val session = state.session ?: return
    val bearing = state.bearing ?: state.lastMovementBearing
    var reverse by remember { mutableStateOf<Double?>(null) }
    val settingDirection = session.phase != Phase.SPRINT
    val label = if (bearing == null && settingDirection) "Tocca la direzione" else "Arrivo stimato"
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 21.sp,
        )
        if (bearing != null && settingDirection) {
            TextButton(onClick = { actions.setBearing(reverse ?: (bearing + 180.0) % 360.0) }) {
                Text("Inverti", fontWeight = FontWeight.Bold)
            }
        }
        IconButton(onClick = { actions.showLiveMap(false) }) {
            Icon(Icons.Default.Close, contentDescription = "Nascondi mappa")
        }
    }
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val height = if (settingDirection) {
        (windowHeight - 570.dp).coerceIn(190.dp, 300.dp)
    } else {
        (windowHeight * 0.35f).coerceIn(195.dp, 340.dp)
    }
    CourseMap(state, actions, Modifier.fillMaxWidth().height(height)) { reverse = it }
}

@Composable
private fun SignalLabel(signal: Signal, modifier: Modifier) {
    val (label, color) = when (signal) {
        Signal.GOOD -> "GPS pronto" to Good
        Signal.WEAK -> "GPS debole" to Amber
        Signal.LOST -> "GPS perso" to Danger
        Signal.SEARCHING -> "GPS in ricerca" to Muted
    }
    Row(
        modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(16.dp)) {
            val active = when (signal) {
                Signal.GOOD -> 3
                Signal.WEAK -> 1
                else -> 0
            }
            repeat(3) { index ->
                val height = size.height * (0.32f + index * 0.30f)
                drawRect(
                    if (index < active) color else color.copy(alpha = 0.32f),
                    Offset(size.width * 0.36f * index, size.height - height),
                    Size(size.width * 0.25f, height),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ClockPanel(state: SessionState, compact: Boolean) {
    val distance = state.config.distanceM
    val seconds = state.secondsLeft
    val (phaseName, value) = when (state.phase) {
        Phase.SEEKING -> return
        Phase.COUNTDOWN -> "Via tra" to "$seconds s"
        Phase.SPRINT -> "In corsa" to formatTime(state.sprintElapsedMs)
        Phase.RECOVERY -> "Recupero" to "$seconds s"
        Phase.PAUSED -> "In pausa" to "$distance m"
        Phase.FINISHED -> "Serie conclusa" to formatTime(state.sprintElapsedMs)
    }
    if (compact && (state.phase == Phase.COUNTDOWN || state.phase == Phase.RECOVERY)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink)
                .padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    phaseName, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = Lime, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
                )
                val previous = state.results.lastOrNull()
                val subtitle = if (previous == null) "Scatto di $distance m" else {
                    "$distance m · Ultimo ${formatTime(previous.elapsedMs)}" + if (previous.weakGps) " (GPS debole)" else ""
                }
                Text(
                    subtitle, Modifier.padding(top = 2.dp),
                    color = Paper, fontSize = 15.sp, lineHeight = 20.sp,
                )
            }
            BasicText(
                value, Modifier.weight(1f),
                style = NumberStyle.copy(
                    color = Paper, fontWeight = FontWeight.Black,
                    letterSpacing = (-0.045).em, textAlign = TextAlign.End,
                ),
                maxLines = 1, autoSize = TextAutoSize.StepBased(14.sp, 54.sp, 1.sp),
            )
        }
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Ink)
            .padding(horizontal = 20.dp, vertical = if (compact) 15.dp else 27.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            phaseName,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            fontWeight = FontWeight.SemiBold,
            color = Lime, textAlign = TextAlign.Center,
            fontSize = if (compact) 18.sp else 25.sp, lineHeight = if (compact) 22.sp else 30.sp,
        )
        BasicText(
            text = value,
            modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) 5.dp else 17.dp),
            style = NumberStyle.copy(
                color = Paper, fontWeight = FontWeight.Black,
                letterSpacing = (-0.045).em, textAlign = TextAlign.Center,
            ),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(14.sp, if (compact) 60.sp else 96.sp, 1.sp),
        )
        if (state.phase == Phase.SPRINT) {
            LinearProgressIndicator(
                progress = { (state.distanceM / distance).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).semantics {
                    contentDescription = "Distanza percorsa"
                },
                color = Lime,
                trackColor = Color(0xFF48523F),
            )
            val covered = state.distanceM.toInt().coerceIn(0, distance)
            val remaining = distance - covered
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "$covered m su $distance m",
                    Modifier.align(Alignment.CenterVertically),
                    color = Paper, fontSize = 15.sp, lineHeight = 20.sp,
                )
                Text(
                    if (remaining == 1) "Manca 1 m" else "Mancano $remaining m",
                    style = NumberStyle, color = Lime, fontSize = 19.sp, lineHeight = 24.sp,
                )
            }
        } else {
            val note = when (state.phase) {
                Phase.COUNTDOWN -> "Al bip, scatta per $distance m."
                Phase.PAUSED -> "Alla ripresa avrai 10 s prima del via."
                Phase.RECOVERY -> "Prossimo scatto di $distance m."
                else -> "Tutti gli scatti sono terminati."
            }
            Text(
                note, color = Paper, textAlign = TextAlign.Center,
                fontSize = 16.sp, lineHeight = 21.sp,
            )
        }
    }
}
