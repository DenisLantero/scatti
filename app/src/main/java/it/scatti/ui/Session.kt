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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import it.scatti.core.Phase
import it.scatti.core.SessionState
import it.scatti.core.Signal
import it.scatti.core.formatTime

@Composable
internal fun SessionScreen(session: SessionState, actions: AppActions) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val count = session.results.size
    val isPaused = session.phase == Phase.PAUSED

    TrainingPage(
        footer = {
            if (isPaused) {
                PrimaryButton("Riprendi", actions::resume, Icons.Default.PlayArrow)
            } else {
                PrimaryButton("Pausa", actions::pause, enabled = session.phase != Phase.FINISHED) {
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
    ) {
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 25.dp, bottom = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(Modifier.size(28.dp))
                Spacer(Modifier.width(9.dp))
                SectionTitle("Scatto ${session.currentRep} di ${session.config.repetitions}")
            }
            if (!isPaused || session.pausedForGps) {
                SignalLabel(session.signal, Modifier.align(Alignment.CenterVertically))
            }
        }
        ClockPanel(session)
        session.results.lastOrNull()?.let { result ->
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 25.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Ultimo scatto · n. ${result.number}",
                    Modifier.align(Alignment.CenterVertically),
                    color = Muted, fontSize = 17.sp, lineHeight = 23.sp,
                )
                Text(
                    formatTime(result.elapsedMs),
                    style = NumberStyle,
                    color = Ink, fontSize = 24.sp,
                )
            }
            if (result.weakGps) WarningLabel("GPS debole · Tempo incerto")
        }
        if (session.pausedForGps) {
            WarningLabel(
                "Segnale GPS perso. Lo scatto ${session.currentRep} resta da fare. Spostati in una zona aperta, poi premi Riprendi.",
                Modifier.padding(top = 16.dp),
            )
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
private fun ClockPanel(state: SessionState) {
    val distance = state.config.distanceM
    val seconds = state.secondsLeft
    val (phaseName, value) = when (state.phase) {
        Phase.SEEKING -> "Ricerca GPS" to "$distance m"
        Phase.COUNTDOWN -> "Via tra" to "$seconds s"
        Phase.SPRINT -> "In corsa" to formatTime(state.sprintElapsedMs)
        Phase.RECOVERY -> "Recupero" to "$seconds s"
        Phase.PAUSED -> "In pausa" to "$distance m"
        Phase.FINISHED -> "Serie conclusa" to formatTime(state.sprintElapsedMs)
    }
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Ink)
            .padding(horizontal = 22.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            phaseName,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            fontWeight = FontWeight.SemiBold,
            color = Lime, textAlign = TextAlign.Center,
            fontSize = 25.sp, lineHeight = 30.sp,
        )
        BasicText(
            text = value,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            style = NumberStyle.copy(
                color = Paper, fontWeight = FontWeight.Black,
                letterSpacing = (-0.045).em, textAlign = TextAlign.Center,
            ),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(14.sp, 96.sp, 1.sp),
        )
        when (state.phase) {
            Phase.SPRINT -> {
                LinearProgressIndicator(
                    progress = { (state.distanceM / distance).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(9.dp).semantics {
                        contentDescription = "Distanza percorsa"
                    },
                    color = Lime,
                    trackColor = Color(0xFF48523F),
                )
                Text(
                    "${state.distanceM.toInt()} m su $distance m",
                    Modifier.padding(top = 15.dp),
                    style = NumberStyle,
                    color = Paper, fontSize = 23.sp,
                )
            }
            else -> {
                val note = when (state.phase) {
                    Phase.SEEKING -> "Il conto alla rovescia di 10 s parte appena il segnale è stabile."
                    Phase.COUNTDOWN -> "Al bip, scatta per $distance m."
                    Phase.PAUSED -> "Alla ripresa avrai 10 s prima del via."
                    Phase.RECOVERY -> "Prossimo scatto di $distance m. Il conto alla rovescia inizia a 10 s."
                    Phase.FINISHED -> "Tutti gli scatti sono terminati."
                    Phase.SPRINT -> error("Unreachable")
                }
                Text(
                    note, color = Paper, textAlign = TextAlign.Center,
                    fontSize = 17.sp, lineHeight = 23.sp,
                )
            }
        }
    }
}
