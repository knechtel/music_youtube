package dev.musicoffline.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val filePath: String,
    val thumbPath: String?,
    val addedAt: Long,
)

/** Biblioteca local: arquivos de áudio em filesDir/music + um índice JSON. */
class Library(context: Context) {
    val musicDir: File = File(context.filesDir, "music").apply { mkdirs() }
    private val indexFile = File(musicDir, "library.json")
    private val lock = Any()

    private val _tracks = MutableStateFlow(load())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    fun contains(id: String) = _tracks.value.any { it.id == id }

    fun add(track: Track) = synchronized(lock) {
        _tracks.value = listOf(track) + _tracks.value.filterNot { it.id == track.id }
        save()
    }

    fun remove(track: Track) = synchronized(lock) {
        File(track.filePath).delete()
        track.thumbPath?.let { File(it).delete() }
        _tracks.value = _tracks.value.filterNot { it.id == track.id }
        save()
    }

    private fun load(): List<Track> = runCatching {
        if (!indexFile.exists()) return emptyList()
        val arr = JSONArray(indexFile.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Track(
                id = o.getString("id"),
                title = o.getString("title"),
                artist = o.optString("artist"),
                durationSec = o.optLong("duration"),
                filePath = o.getString("file"),
                thumbPath = o.optString("thumb").ifEmpty { null },
                addedAt = o.optLong("addedAt"),
            )
        }.filter { File(it.filePath).exists() }
    }.getOrDefault(emptyList())

    private fun save() {
        val arr = JSONArray()
        _tracks.value.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("duration", t.durationSec)
                    .put("file", t.filePath)
                    .put("thumb", t.thumbPath ?: "")
                    .put("addedAt", t.addedAt)
            )
        }
        val tmp = File(musicDir, "library.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(indexFile)
    }
}
