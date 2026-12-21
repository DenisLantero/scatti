package it.scatti.map

import com.google.protobuf.CodedInputStream
import it.scatti.core.GeoPoint
import it.scatti.core.RoadLine
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.sinh

// https://shortbread-tiles.org/schema/1.1/#streets-and-transport
// https://github.com/mapbox/vector-tile-spec/blob/master/2.1/vector_tile.proto
private val roadKinds = setOf(
    "footway", "path", "pedestrian", "track", "living_street", "residential", "service",
    "unclassified", "tertiary", "secondary", "primary", "cycleway",
)
private val restrictedFootAccess = setOf("no", "limited", "private")

private data class Vertex(val x: Int, val y: Int) {
    fun point(tile: TileId, extent: Int): GeoPoint {
        val n = 1 shl tile.z
        val u = (tile.x + x.toDouble() / extent) / n
        val v = (tile.y + y.toDouble() / extent) / n
        return GeoPoint(Math.toDegrees(atan(sinh(PI * (1 - 2 * v)))), (u * 360 + 360) % 360 - 180)
    }
}

private data class Edge(val a: Vertex, val b: Vertex, val kind: String)

private data class Way(
    val path: List<Vertex>,
    val kind: String,
    val level: Int,
    val name: String?,
) {
    fun edge(i: Int): Edge {
        val a = path[i - 1]
        val b = path[i]
        return if (a.x < b.x || (a.x == b.x && a.y < b.y)) Edge(a, b, kind) else Edge(b, a, kind)
    }
}

internal const val MAX_VECTOR_BYTES = 3 * 1024 * 1024

/** Read only roads and names. Timed results, precise fixes and direction choices stay on the phone. */
internal fun streetLines(tile: TileId, bytes: ByteArray): List<RoadLine> {
    require(bytes.size <= MAX_VECTOR_BYTES)
    val roads = mutableListOf<Way>()
    val names = mutableMapOf<Edge, String>()
    var extent = 4096
    val input = CodedInputStream.newInstance(bytes)
    while (!input.isAtEnd) {
        val tag = input.readTag()
        if (tag != 26) { // Tile.layers
            require(input.skipField(tag))
            continue
        }
        val layer = input.readByteArray()
        val name = layerName(layer)
        if (name != "streets" && name != "street_labels") continue
        val data = StreetLayer(layer)
        if (name == "streets") {
            extent = data.extent
            data.ways(false) { roads.add(it) }
        } else {
            // Shortbread keeps names in a separate layer. Join only an identical
            // segment, in either direction, so a nearby parallel street cannot lend its name.
            data.ways(true) { way ->
                if (way.name != null) {
                    for (i in 1 until way.path.size) names[way.edge(i)] = way.name
                }
            }
        }
    }
    return roads.map { way ->
        val label = way.name ?: (1 until way.path.size).firstNotNullOfOrNull { names[way.edge(it)] }
        RoadLine(way.path.map { it.point(tile, extent) }, label, way.kind, way.level)
    }
}

private fun layerName(layer: ByteArray): String? {
    val input = CodedInputStream.newInstance(layer)
    while (!input.isAtEnd) {
        val tag = input.readTag()
        if (tag == 10) return input.readStringRequireUtf8()
        require(input.skipField(tag))
    }
    return null
}

private class StreetLayer(bytes: ByteArray) {
    private val keys = mutableListOf<String>()
    private val values = mutableListOf<String?>()
    private val features = mutableListOf<ByteArray>()
    private var pointBudget = 120_000
    var extent = 4096
        private set

    init {
        val input = CodedInputStream.newInstance(bytes)
        while (!input.isAtEnd) {
            require(features.size + keys.size + values.size < 50_000)
            when (val tag = input.readTag()) {
                18 -> features += input.readByteArray()
                26 -> keys += input.readStringRequireUtf8()
                34 -> values += readValue(CodedInputStream.newInstance(input.readByteArray()))
                40 -> extent = input.readUInt32().also { require(it in 1..65536) }
                else -> require(input.skipField(tag))
            }
        }
    }

    private fun readValue(input: CodedInputStream): String? {
        while (!input.isAtEnd) {
            when (val tag = input.readTag()) {
                10 -> return input.readStringRequireUtf8()
                56 -> return input.readBool().toString()
                else -> require(input.skipField(tag))
            }
        }
        return null
    }

    fun ways(labels: Boolean, accept: (Way) -> Unit) {
        for (feature in features) {
            val input = CodedInputStream.newInstance(feature)
            val properties = mutableMapOf<String, String?>()
            var type = 0
            var geometry: ByteArray? = null
            while (!input.isAtEnd) {
                when (val tag = input.readTag()) {
                    18 -> {
                        val indices = CodedInputStream.newInstance(input.readByteArray())
                        while (!indices.isAtEnd) {
                            val key = keys.getOrNull(indices.readUInt32())
                            val value = values.getOrNull(indices.readUInt32())
                            if (key != null) properties[key] = value
                        }
                    }
                    24 -> type = input.readEnum()
                    34 -> geometry = input.readByteArray()
                    else -> require(input.skipField(tag))
                }
            }
            if (type != 2 || geometry == null) continue
            val kind = properties["kind"] ?: continue
            val name = properties["name"]?.trim()?.takeIf(String::isNotBlank)?.take(100)
            if (kind !in roadKinds || (labels && name == null)) continue
            if (properties["rail"] == "true" || properties["foot"] in restrictedFootAccess) continue
            if (kind == "cycleway" && properties["foot"] != "yes" && !labels) continue
            val level = when {
                properties["bridge"] == "true" -> 1
                properties["tunnel"] == "true" -> -1
                else -> 0
            }
            readLines(geometry) { path -> accept(Way(path, kind, level, name)) }
        }
    }

    // MVT LineString: MoveTo and LineTo with signed deltas. A new MoveTo starts
    // a disconnected line but the delta cursor survives across all parts of the feature.
    private fun readLines(bytes: ByteArray, accept: (List<Vertex>) -> Unit) {
        val input = CodedInputStream.newInstance(bytes)
        var x = 0
        var y = 0
        var path = mutableListOf<Vertex>()
        while (!input.isAtEnd) {
            val command = input.readUInt32()
            val count = command ushr 3
            require(count in 1..pointBudget)
            pointBudget -= count
            when (command and 7) {
                1 -> {
                    require(count == 1)
                    if (path.size >= 2) accept(path)
                    path = mutableListOf()
                }
                2 -> require(path.isNotEmpty())
                else -> throw IllegalArgumentException("Invalid MVT line")
            }
            // Tile buffers intentionally include a short overlap across seams.
            repeat(count) {
                x += input.readSInt32()
                y += input.readSInt32()
                require(x in -extent..2 * extent && y in -extent..2 * extent)
                path += Vertex(x, y)
            }
        }
        if (path.size >= 2) accept(path)
    }
}
