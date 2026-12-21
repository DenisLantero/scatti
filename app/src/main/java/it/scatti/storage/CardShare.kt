package it.scatti.storage

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import it.scatti.core.WorkoutRecord
import it.scatti.map.renderWorkoutCard
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class CardProvider : FileProvider()

/** Only this cache subdirectory is visible to FileProvider. Each share gets its own URI. */
internal class CardShare(cacheDir: File) {
    private val directory = File(cacheDir, "shared-cards")

    fun clean(deletedId: Long? = null, now: Long = System.currentTimeMillis()) {
        val oldest = now - TimeUnit.DAYS.toMillis(1)
        directory.listFiles()?.forEach {
            if (it.lastModified() < oldest || (deletedId != null && it.name.startsWith("$deletedId-"))) {
                it.delete()
            }
        }
    }

    suspend fun prepare(context: Context, record: WorkoutRecord): Intent = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        clean()
        check(directory.isDirectory || directory.mkdirs())
        val file = File.createTempFile("${record.startedAtMs}-", ".png", directory)
        var ready = false
        try {
            val bitmap = renderWorkoutCard(app, record)
            try {
                currentCoroutineContext().ensureActive()
                file.outputStream().buffered().use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                }
            } finally {
                bitmap.recycle()
            }
            currentCoroutineContext().ensureActive()
            val date = Instant.ofEpochMilli(record.startedAtMs).atZone(ZoneId.systemDefault()).toLocalDate()
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.cards", file, "Scatti-$date.png")
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, "Scatti · ${record.config.distanceM} m")
                clipData = ClipData.newUri(app.contentResolver, "Scatti", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ready = true
            }
        } finally {
            if (!ready) file.delete()
        }
    }
}
