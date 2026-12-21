package it.scatti.storage

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class CardShareTest {
    @Test
    fun removesOnlyExpiredCardsAndDeletedSeries() {
        val cache = Files.createTempDirectory("scatti-cache").toFile()
        try {
            val cards = File(cache, "shared-cards").apply { mkdir() }
            val now = System.currentTimeMillis()
            fun create(name: String) = File(cards, name).apply { createNewFile() }
            create("42-1234.png")
            create("420-1234.png")
            create("25-9876.png").setLastModified(now - TimeUnit.DAYS.toMillis(2))
            File(cache, "42-original.json").createNewFile()
            CardShare(cache).clean(deletedId = 42, now = now)
            assertEquals(listOf("420-1234.png"), cards.list()?.toList())
            assertEquals(true, File(cache, "42-original.json").exists())
        } finally {
            cache.deleteRecursively()
        }
    }
}
