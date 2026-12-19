package it.scatti.storage

import it.scatti.core.GeoPoint
import it.scatti.core.SprintResult
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** One atomically replaced file per series. Only completed repetitions enter the archive. */
class WorkoutArchive(private val directory: File) {
    data class History(val records: List<WorkoutRecord>, val unreadable: Int)

    fun save(record: WorkoutRecord) {
        require(record.results.isNotEmpty())
        check(directory.isDirectory || directory.mkdirs())
        val target = file(record.startedAtMs)
        val pending = File(directory, "${target.name}.pending")
        val bytes = record.toJson().toString().toByteArray(Charsets.UTF_8)
        try {
            FileOutputStream(pending).use {
                it.write(bytes)
                it.fd.sync()
            }
            Files.move(
                pending.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            pending.delete()
        }
    }

    fun delete(id: Long) {
        Files.deleteIfExists(file(id).toPath())
    }

    fun load(): History {
        if (!directory.exists()) return History(emptyList(), 0)
        val files = checkNotNull(directory.listFiles())
        var unreadable = 0
        val records = files.mapNotNull { source ->
            if (source.extension != "json" || source.nameWithoutExtension.toLongOrNull() == null) {
                return@mapNotNull null
            }
            try {
                parse(JSONObject(source.readText())).also {
                    require(it.startedAtMs.toString() == source.nameWithoutExtension)
                }
            } catch (_: Exception) {
                // Leave the original intact. One bad file must not hide the rest of the history.
                unreadable++
                null
            }
        }
        return History(records.sortedByDescending { it.startedAtMs }, unreadable)
    }

    private fun file(id: Long) = File(directory, "$id.json")

    private fun WorkoutRecord.toJson() = JSONObject().apply {
        put("version", 1)
        put("start", startedAtMs)
        put("meters", config.distanceM)
        put("reps", config.repetitions)
        put("rest", config.recoverySec)
        put("results", JSONArray().also { all ->
            results.forEach { result ->
                all.put(JSONObject().apply {
                    put("elapsed", result.elapsedMs)
                    put("weak", result.weakGps)
                    put("path", JSONArray().also { points ->
                        result.path.forEach { points.put(JSONArray().put(it.latitude).put(it.longitude)) }
                    })
                })
            }
        })
    }

    private fun parse(json: JSONObject): WorkoutRecord {
        require(json.getInt("version") == 1)
        val config = WorkoutConfig(json.getInt("meters"), json.getInt("reps"), json.getInt("rest"))
        val results = json.getJSONArray("results")
        require(results.length() in 1..config.repetitions)
        return WorkoutRecord(json.getLong("start"), config, List(results.length()) { index ->
            val sprint = results.getJSONObject(index)
            val path = sprint.getJSONArray("path")
            val elapsed = sprint.getLong("elapsed")
            require(elapsed > 0)
            SprintResult(index + 1, elapsed, sprint.getBoolean("weak"), List(path.length()) { i ->
                val pair = path.getJSONArray(i)
                val point = GeoPoint(pair.getDouble(0), pair.getDouble(1))
                require(point.latitude in -90.0..90.0 && point.longitude in -180.0..180.0)
                point
            })
        })
    }
}
