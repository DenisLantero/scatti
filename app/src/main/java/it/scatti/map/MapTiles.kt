package it.scatti.map

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import it.scatti.core.RoadLine
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody

private const val USER_AGENT = "ScattiAndroid/1.2 (+https://github.com/DenisLantero/scatti)"

internal fun TileId.asRequest(): Request = Request.Builder()
    .url("https://tile.openstreetmap.org/$z/$x/$y.png")
    .header("User-Agent", USER_AGENT)
    .build()

internal fun TileId.streetRequest(): Request = Request.Builder()
    .url("https://vector.openstreetmap.org/shortbread_v1/$z/$x/$y.mvt")
    .header("User-Agent", USER_AGENT)
    .build()

/** One shared HTTP cache honors the tile server's freshness rules and revalidates expired tiles. */
internal object MapTiles {
    private var client: OkHttpClient? = null

    @Synchronized
    private fun client(context: Context): OkHttpClient = client ?: OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "osm"), 50L * 1024 * 1024))
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 3 })
        .callTimeout(8, TimeUnit.SECONDS)
        .followRedirects(false)
        .build().also { client = it }

    suspend fun load(context: Context, id: TileId): ImageBitmap? = read(context, id.asRequest()) { body ->
        if (body.contentType()?.subtype == "png") BitmapFactory.decodeStream(body.byteStream())?.asImageBitmap()
        else null
    }

    suspend fun roads(context: Context, id: TileId): List<RoadLine>? = read(context, id.streetRequest()) { body ->
        if (body.contentType()?.subtype != "vnd.mapbox-vector-tile" ||
            body.source().request(MAX_VECTOR_BYTES + 1L)
        ) return@read null
        streetLines(id, body.bytes())
    }

    private suspend fun <T> read(context: Context, request: Request, decode: (ResponseBody) -> T?): T? =
        withContext(Dispatchers.IO) {
            val call = client(context).newCall(request)
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        continuation.resume(null)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val result = try {
                            response.use {
                                if (it.isSuccessful && continuation.isActive) it.body?.let(decode) else null
                            }
                        } catch (_: IOException) {
                            null
                        } catch (_: IllegalArgumentException) {
                            null // Invalid map data must not stop a running session.
                        }
                        continuation.resume(result)
                    }
                })
            }
        }
}
