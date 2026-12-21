package it.scatti.storage

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import it.scatti.core.SprintResult
import it.scatti.core.WorkoutConfig
import it.scatti.core.WorkoutRecord
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardShareIntentTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    @Suppress("DEPRECATION")
    fun sharesOneReadablePngAndNeverExposesTheArchiveOrOtherCacheFiles() = runBlocking {
        val record = WorkoutRecord(
            startedAtMs = 1_700_010_200_000L,
            config = WorkoutConfig.presets.first(),
            results = listOf(SprintResult(1, 16_200L, false, emptyList())),
        )
        val cards = CardShare(context.cacheDir)
        try {
            val intent = cards.prepare(context, record)
            assertEquals(Intent.ACTION_SEND, intent.action)
            assertEquals("image/png", intent.type)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            assertNull(intent.getStringExtra(Intent.EXTRA_TEXT))
            val content = requireNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            assertEquals("content", content.scheme)
            assertEquals("${context.packageName}.cards", content.authority)
            assertEquals(1, intent.clipData?.itemCount)
            assertEquals(content, intent.clipData?.getItemAt(0)?.uri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(content)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            assertEquals("image/png", bounds.outMimeType)
            assertTrue(bounds.outHeight > 0 && bounds.outWidth > 0)
            val next = cards.prepare(context, record).getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            assertNotEquals(content, next)
            for (file in listOf(File(context.noBackupFilesDir, "serie/1.json"), File(context.cacheDir, "any.png"))) {
                assertThrows(IllegalArgumentException::class.java) {
                    FileProvider.getUriForFile(context, "${context.packageName}.cards", file)
                }
            }
        } finally {
            cards.clean(deletedId = record.startedAtMs)
        }
    }
}
