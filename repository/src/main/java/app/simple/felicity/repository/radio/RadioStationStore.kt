package app.simple.felicity.repository.radio

import android.content.Context
import android.util.Log
import app.simple.felicity.repository.models.Audio
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A single internet radio stream discovered in an imported playlist file.
 *
 * @param name   Display name taken from the playlist's #EXTINF / TitleN field, or the URL host.
 * @param url    The http(s) stream URL.
 * @param source Key (SAF URI string) of the playlist file the stream came from, so the
 *               entry can be refreshed or dropped together with that file.
 */
data class RadioStation(
        val name: String,
        val url: String,
        val source: String
) {
    /**
     * Builds a transient (never persisted) [Audio] that the playback pipeline can queue.
     * The id is negative so it can never collide with a real Room row id.
     */
    fun toAudio(): Audio {
        return Audio().also {
            it.id = -1L - (url.hashCode().toLong() and 0x7FFFFFFFL)
            it.hash = 0L
            it.uri = url
            it.name = name
            it.title = name
            it.artist = runCatching { java.net.URI(url).host }.getOrNull() ?: url
        }
    }
}

/**
 * Tiny JSON-file-backed store for internet radio streams found in imported
 * M3U/M3U8/PLS playlists. The Room library is keyed by on-disk file hashes, so
 * network streams cannot live there; this keeps them out of the schema entirely
 * (no migration) while still letting the user browse and play them.
 *
 * Stored at `filesDir/radio_stations.json`.
 *
 * @author Hamza417
 */
object RadioStationStore {

    private const val TAG = "RadioStationStore"
    private const val FILE_NAME = "radio_stations.json"

    private const val KEY_NAME = "name"
    private const val KEY_URL = "url"
    private const val KEY_SOURCE = "source"

    private val lock = Any()

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    /** Returns every stored station, in insertion order. */
    fun getAll(context: Context): List<RadioStation> = synchronized(lock) { read(context) }

    /** Replaces every station that came from [source] with [stations]. */
    fun replaceForSource(context: Context, source: String, stations: List<RadioStation>) {
        synchronized(lock) {
            val kept = read(context).filter { it.source != source }
            write(context, kept + stations)
        }
    }

    /** Removes every station whose source playlist is not in [validSources]. */
    fun retainSources(context: Context, validSources: Set<String>) {
        synchronized(lock) {
            val all = read(context)
            val kept = all.filter { it.source in validSources }
            if (kept.size != all.size) write(context, kept)
        }
    }

    private fun read(context: Context): List<RadioStation> {
        val f = file(context)
        if (!f.exists()) return emptyList()
        return try {
            val array = JSONArray(f.readText(Charsets.UTF_8))
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val url = obj.optString(KEY_URL)
                if (url.isNullOrBlank()) return@mapNotNull null
                RadioStation(
                        name = obj.optString(KEY_NAME).ifBlank { url },
                        url = url,
                        source = obj.optString(KEY_SOURCE)
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read radio stations", e)
            emptyList()
        }
    }

    private fun write(context: Context, stations: List<RadioStation>) {
        try {
            val array = JSONArray()
            stations.forEach {
                array.put(JSONObject()
                              .put(KEY_NAME, it.name)
                              .put(KEY_URL, it.url)
                              .put(KEY_SOURCE, it.source))
            }
            file(context).writeText(array.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write radio stations", e)
        }
    }
}
