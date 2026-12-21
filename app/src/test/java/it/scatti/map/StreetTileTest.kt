package it.scatti.map

import com.google.protobuf.CodedOutputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreetTileTest {
    private val id = TileId(14, 8000, 7800)

    @Test
    fun onlyRequestsTileNumbersAndUsesTheNormalHttpCache() {
        val request = id.streetRequest()
        assertEquals("https://vector.openstreetmap.org/shortbread_v1/14/8000/7800.mvt", request.url.toString())
        assertEquals(id.asRequest().header("User-Agent"), request.header("User-Agent"))
        assertNull(request.body)
        assertFalse(request.cacheControl.noCache)
    }

    @Test
    fun joinsReversedLabelsFollowsTheBendAndKeepsDisconnectedLinesSeparate() {
        val tile = message {
            writeByteArray(3, layer("streets", listOf(line("footway", geometry = {
                move(100, 100)
                lineTo(200, 0, 0, 300)
                move(100, 100)
                lineTo(100, 100)
            }))))
            writeByteArray(3, layer("street_labels", listOf(line("footway", name = "Viale della prova", geometry = {
                move(300, 400)
                lineTo(0, -300)
            }))))
            writeByteArray(3, layer("buildings", emptyList()))
        }
        val paths = streetLines(id, tile)
        assertEquals(2, paths.size)
        assertEquals("Viale della prova", paths.first().name)
        assertNull(paths.last().name)
        val a = paths.first().points
        assertEquals(3, a.size)
        assertEquals(a[0].latitude, a[1].latitude)
        assertEquals(a[1].longitude, a[2].longitude)
        assertTrue(a[2].latitude < a[1].latitude)
        val last = paths.last().points.last().project()
        assertEquals((id.x + 500.0 / 4096) / 16384, last.x, 1e-10)
        assertEquals((id.y + 600.0 / 4096) / 16384, last.y, 1e-10)
    }

    @Test
    fun ignoresRailRestrictedWaysAndMotorwaysAndKeepsBridgeLevel() {
        val ways = listOf(
            line("rail"), line("motorway"), line("residential", foot = "no"),
            line("service", foot = "limited"), line("cycleway"), line("footway", bridge = true),
            line("cycleway", foot = "yes"),
        )
        val lines = streetLines(id, message { writeByteArray(3, layer("streets", ways)) })
        assertEquals(listOf("footway", "cycleway"), lines.map { it.kind })
        assertEquals(1, lines.first().level)
        assertEquals(0, lines.last().level)
    }

    @Test
    fun malformedDataDoesNotAllocateFromUntrustedCounts() {
        val invalid = line("path", geometry = { writeUInt32NoTag(Int.MAX_VALUE) })
        assertFails { streetLines(id, message { writeByteArray(3, layer("streets", listOf(invalid))) }) }
        assertFails { streetLines(id, ByteArray(MAX_VECTOR_BYTES + 1)) }
    }

    private fun message(block: CodedOutputStream.() -> Unit): ByteArray {
        val buffer = ByteArrayOutputStream()
        CodedOutputStream.newInstance(buffer).apply(block).flush()
        return buffer.toByteArray()
    }

    private fun CodedOutputStream.move(dx: Int, dy: Int) {
        writeUInt32NoTag(9)
        writeSInt32NoTag(dx)
        writeSInt32NoTag(dy)
    }

    private fun CodedOutputStream.lineTo(vararg deltas: Int) {
        writeUInt32NoTag(deltas.size / 2 * 8 + 2)
        deltas.forEach(::writeSInt32NoTag)
    }

    private val keys = listOf("kind", "foot", "name", "bridge")
    private val values = mutableListOf<Any>()

    private fun line(
        kind: String, name: String? = null, foot: String? = null, bridge: Boolean = false,
        geometry: CodedOutputStream.() -> Unit = { move(12, 31); lineTo(-18, 30) },
    ) = message {
        writeEnum(3, 2)
        writeByteArray(2, message {
            listOf(kind, foot, name, bridge).forEachIndexed { index, value ->
                if (value != null) {
                    writeUInt32NoTag(index)
                    writeUInt32NoTag(values.size)
                    values += value
                }
            }
        })
        writeByteArray(4, message(geometry))
    }

    private fun layer(name: String, features: List<ByteArray>) = message {
        writeString(1, name)
        features.forEach { writeByteArray(2, it) }
        keys.forEach { writeString(3, it) }
        values.forEach { value ->
            writeByteArray(4, message {
                if (value is Boolean) writeBool(7, value) else writeString(1, value.toString())
            })
        }
        writeUInt32(5, 4096)
        writeUInt32(15, 2)
    }
}
