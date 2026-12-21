package it.scatti.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import it.scatti.core.RoadNetwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class StreetMapData(
    val network: RoadNetwork? = null,
    val loading: Boolean = false,
    val missing: Boolean = false,
)

/** Cancel requests when the map leaves the screen. GPS updates inside one tile set reuse the graph. */
@Composable
internal fun rememberStreetMap(ids: List<TileId>, attempt: Int): StreetMapData {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (ids.isEmpty() || !lifecycle.isAtLeast(Lifecycle.State.RESUMED)) return StreetMapData()
    val roads by key(attempt) {
        produceState(StreetMapData(loading = true), ids) {
            delay(180)
            val pieces = coroutineScope { ids.map { id -> async { MapTiles.roads(context, id) } }.awaitAll() }
            val network = withContext(Dispatchers.Default) {
                val ways = pieces.filterNotNull().flatten()
                if (ways.isNotEmpty()) RoadNetwork(ways) else null
            }
            value = StreetMapData(network = network, missing = pieces.any { it == null })
        }
    }
    return roads
}
