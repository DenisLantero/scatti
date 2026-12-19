package it.scatti.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.scatti.AppActions
import it.scatti.AppState
import it.scatti.GpsStatus
import it.scatti.LocationIssue
import it.scatti.core.GeoPoint
import it.scatti.core.Phase
import it.scatti.map.LiveSprintMap
import it.scatti.map.destination
import it.scatti.service.ACQUISITION_SECONDS
import kotlin.math.ceil
import kotlin.math.roundToInt

internal fun Double.metres() = "±${ceil(this).toInt()} m"

@Composable
internal fun GpsReadout(gps: GpsStatus, modifier: Modifier = Modifier) {
    val accuracy = gps.accuracyM
    val details = listOfNotNull(
        accuracy?.let { "Precisione ${it.metres()}" },
        gps.visibleSatellites?.let { "Satelliti usati ${gps.usedSatellites ?: 0} su $it" },
    ).joinToString(" · ")
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(Ink).padding(18.dp)) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text("Ricerca GPS", color = Lime, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            Text(
                "${gps.waitedSec} / $ACQUISITION_SECONDS s", color = Paper,
                style = NumberStyle, fontSize = 17.sp, modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        LinearProgressIndicator(
            progress = { (gps.waitedSec.toFloat() / ACQUISITION_SECONDS).coerceIn(0f, 1f) },
            color = Lime, trackColor = Muted, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        )
        Text(
            details.ifEmpty { "Nessuna posizione GPS recente" },
            color = Paper, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
        )
        val help = when {
            accuracy == null -> "Esci all’aperto, lontano dai palazzi. Il conto alla rovescia parte quando il GPS è pronto."
            accuracy > 20.0 -> "Serve una precisione entro 20 m. Cerca un punto a cielo aperto."
            else -> "Verifico che la posizione sia stabile. Con GPS debole il tempo sarà segnato come incerto."
        }
        Text(help, Modifier.padding(top = 5.dp), color = Pale, fontSize = 14.sp, lineHeight = 19.sp)
    }
}

private data class MapAnchor(val point: GeoPoint?, val accuracyM: Double?, val label: String?)

private fun AppState.mapAnchor(): MapAnchor {
    val current = session
    if (current != null && current.phase != Phase.SEEKING) {
        val fix = current.lastFix
        return MapAnchor(current.livePath.firstOrNull() ?: fix?.point, fix?.accuracyM, null)
    }
    val gpsPoint = gps.point
    val hint = areaHint
    if (gpsPoint != null && (hint == null || (gps.accuracyM ?: Double.MAX_VALUE) <= 20.0 ||
            (gps.accuracyM ?: Double.MAX_VALUE) <= hint.accuracyM + hint.ageSec * 1.5)
    ) {
        return MapAnchor(gpsPoint, gps.accuracyM, null)
    }
    if (hint != null) {
        val age = when {
            hint.ageSec >= 60 -> "Ultima posizione · ${hint.ageSec / 60} min fa"
            hint.ageSec >= 10 -> "Ultima posizione · ${hint.ageSec} s fa"
            else -> "Zona approssimativa"
        }
        return MapAnchor(hint.point, hint.accuracyM, age)
    }
    return MapAnchor(null, null, "Schema senza posizione")
}

@Composable
internal fun CourseMap(state: AppState, actions: AppActions, modifier: Modifier = Modifier) {
    val session = state.session
    val config = session?.config ?: state.preview ?: return
    val anchor = state.mapAnchor()
    if (session != null && anchor.label != null) {
        Text(
            anchor.label, Modifier.padding(bottom = 6.dp),
            color = Muted, fontSize = 14.sp, lineHeight = 18.sp,
        )
    }
    LiveSprintMap(
        origin = anchor.point ?: GeoPoint(0.0, 0.0),
        distanceM = config.distanceM,
        bearing = state.bearing,
        onBearing = { actions.setBearing(it) },
        modifier = modifier,
        path = session?.livePath.orEmpty(),
        remainingM = (config.distanceM - (session?.distanceM ?: 0.0)).coerceAtLeast(0.0),
        accuracyM = anchor.accuracyM,
        interactive = session?.phase != Phase.SPRINT,
        streets = anchor.point != null && state.mapEnabled,
    )
}

@Composable
internal fun PreviewScreen(state: AppState, actions: AppActions) {
    val config = state.preview ?: return
    if (state.example) {
        BackHandler { actions.showExample(false) }
        ExampleCourse(config.distanceM) { actions.showExample(false) }
        return
    }
    val bearing = state.bearing
    val gps = state.gps
    val anchor = state.mapAnchor()
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    TrainingPage(
        footer = { PrimaryButton("Avvia serie", { actions.start(config) }, Icons.Default.PlayArrow) },
        mapPanel = {
            CourseMap(state, actions, Modifier.fillMaxWidth().height((windowHeight * 0.38f).coerceIn(220.dp, 375.dp)))
            Text(
                if (bearing == null) "Tocca la mappa nella direzione in cui correrai. Il cerchio indica ${config.distanceM} m."
                else "La bandiera indica l’arrivo in linea retta. In corsa si aggiorna con la tua direzione e i metri rimasti.",
                Modifier.padding(top = 12.dp), color = Ink, fontSize = 16.sp, lineHeight = 21.sp,
            )
            if (gps.issue != null) {
                val reason = when (gps.issue) {
                    LocationIssue.PERMISSION -> "Per cronometrare, consenti la posizione precisa durante l’uso."
                    LocationIssue.DISABLED -> "Attiva la posizione del telefono per cronometrare."
                    LocationIssue.UNAVAILABLE -> "Il GPS del telefono non è disponibile."
                }
                WarningLabel(reason, Modifier.padding(top = 10.dp))
            } else if (gps.accuracyM == null || gps.accuracyM > 20.0) {
                Text(
                    "Per il via serve il GPS all’aperto. Intanto puoi scegliere la direzione.",
                    Modifier.padding(top = 9.dp), color = Amber, fontSize = 14.sp, lineHeight = 19.sp,
                )
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { actions.showExample(true) }) { Text("Prova senza GPS", fontWeight = FontWeight.Bold) }
                if (gps.issue != null) {
                    TextButton(onClick = actions::locationSettings) { Text("Impostazioni posizione") }
                } else if (bearing != null) {
                    TextButton(onClick = { actions.setBearing(null) }) { Text("Azzera direzione") }
                }
            }
            Text(
                "OpenStreetMap riceve la zona visualizzata. La serie funziona anche senza rete.",
                Modifier.padding(bottom = 10.dp), color = Muted, fontSize = 13.sp, lineHeight = 18.sp,
            )
        },
    ) {
        TopBar("Mappa dello scatto", actions::closeMap)
        val signal = when {
            anchor.label != null -> anchor.label
            gps.accuracyM != null && gps.accuracyM <= 8 -> "GPS pronto"
            gps.accuracyM != null && gps.accuracyM <= 20 -> "GPS debole"
            else -> "Posizione indicativa"
        }
        val quality = anchor.accuracyM?.let { " · ${it.metres()}" }.orEmpty()
        Text(
            signal + quality, color = if ((gps.accuracyM ?: Double.MAX_VALUE) <= 8) Good else Muted,
            fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp,
        )
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            SectionTitle(
                if (bearing == null) "Scegli la direzione · ${config.distanceM} m" else "Arrivo stimato a ${config.distanceM} m",
                Modifier.align(Alignment.CenterVertically).heightIn(min = 26.dp),
            )
            if (bearing != null) {
                TextButton(onClick = { actions.setBearing((bearing + 180) % 360) }) {
                    Text("Inverti", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** A separate, simulated course with no GPS measurement or workout record. */
@Composable
private fun ExampleCourse(distance: Int, onBack: () -> Unit) {
    val park = GeoPoint(45.4742, 9.1740)
    var direction by rememberSaveable { mutableDoubleStateOf(54.0) }
    var fraction by rememberSaveable { mutableFloatStateOf(0f) }
    val completed = (fraction * distance).roundToInt()
    TrainingPage(
        footer = { PrimaryButton("Torna all’anteprima", onBack) },
        mapPanel = {
            LiveSprintMap(
                origin = park,
                distanceM = distance,
                bearing = direction,
                onBearing = { direction = it },
                modifier = Modifier.fillMaxWidth().height(310.dp),
                path = listOf(park, park.destination(direction, completed.toDouble())),
                remainingM = (distance - completed).toDouble(),
            )
            Text(
                "Tocca la mappa per cambiare direzione. Sposta il cursore per simulare lo scatto.",
                Modifier.padding(top = 14.dp), fontSize = 16.sp, lineHeight = 22.sp,
            )
            Slider(
                value = fraction,
                onValueChange = { fraction = it },
                colors = SliderDefaults.colors(thumbColor = Ink, activeTrackColor = Good, inactiveTrackColor = Rule),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Partenza", color = Muted)
                Text("$completed m su $distance m", fontWeight = FontWeight.Bold)
            }
        },
    ) {
        TopBar("Prova senza GPS", onBack)
        Kicker("Esempio · Parco Sempione", Good)
        val remaining = distance - completed
        val progress = when (remaining) {
            0 -> "Arrivo"
            1 -> "Manca 1 m"
            else -> "Mancano $remaining m"
        }
        SectionTitle(progress, Modifier.padding(vertical = 7.dp))
        Text(
            "Percorso simulato. Nessun tempo verrà salvato.",
            Modifier.padding(bottom = 12.dp), color = Muted, fontSize = 15.sp, lineHeight = 20.sp,
        )
    }
}
