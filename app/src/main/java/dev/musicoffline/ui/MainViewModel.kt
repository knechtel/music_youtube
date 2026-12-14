package dev.musicoffline.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.musicoffline.App
import dev.musicoffline.data.SearchResult
import dev.musicoffline.data.Track
import dev.musicoffline.player.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlayerUi(
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artPath: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

data class SearchUi(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<SearchResult> = emptyList(),
    val error: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val appRef = app as App
    val library = appRef.library
    val downloader = appRef.downloader

    val tracks = library.tracks
    val jobs = downloader.jobs
    val engine = downloader.engine

    private val _player = MutableStateFlow(PlayerUi())
    val player = _player.asStateFlow()

    private val _search = MutableStateFlow(SearchUi())
    val search = _search.asStateFlow()
    private var searchJob: Job? = null

    private var controller: MediaController? = null

    init {
        viewModelScope.launch {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val c = MediaController.Builder(app, token).buildAsync().await()
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            refresh()
            while (isActive) {
                if (c.isPlaying) refresh()
                delay(500)
            }
        }
    }

    private fun refresh() {
        val c = controller ?: return
        val item = c.currentMediaItem
        val meta = c.mediaMetadata
        _player.value = PlayerUi(
            mediaId = item?.mediaId,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            artPath = meta.artworkUri?.path,
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition,
            durationMs = c.duration.coerceAtLeast(0),
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
        )
    }

    // ---------- Reprodução ----------

    private fun Track.toMediaItem(): MediaItem {
        val uri = Uri.fromFile(File(filePath))
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setArtworkUri(thumbPath?.let { Uri.fromFile(File(it)) })
                    .build()
            )
            .build()
    }

    fun play(queue: List<Track>, index: Int, shuffle: Boolean = false) {
        val c = controller ?: return
        if (queue.isEmpty()) return
        c.shuffleModeEnabled = shuffle
        val start = if (shuffle) queue.indices.random() else index
        c.setMediaItems(queue.map { it.toMediaItem() }, start, 0)
        c.prepare()
        c.play()
    }

    fun togglePlay() = controller?.let { if (it.isPlaying) it.pause() else it.play() }
    fun next() = controller?.seekToNext()
    fun previous() = controller?.seekToPrevious()
    fun seekTo(ms: Long) = controller?.seekTo(ms).also { refresh() }
    fun toggleShuffle() = controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = controller?.let {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun delete(track: Track) {
        controller?.let { c ->
            for (i in c.mediaItemCount - 1 downTo 0) {
                if (c.getMediaItemAt(i).mediaId == track.id) c.removeMediaItem(i)
            }
        }
        library.remove(track)
    }

    // ---------- Busca / download ----------

    fun onQueryChange(q: String) = _search.update { it.copy(query = q) }

    fun runSearch() {
        val q = _search.value.query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        _search.update { it.copy(loading = true, error = null) }
        searchJob = viewModelScope.launch {
            try {
                val results = downloader.search(q)
                _search.update { it.copy(loading = false, results = results) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _search.update { it.copy(loading = false, error = e.message?.take(300) ?: "Erro na busca") }
            }
        }
    }

    fun download(result: SearchResult) = downloader.enqueue(result.url, result.title, result.id)
    fun downloadUrl(url: String) = downloader.enqueue(url, url)

    override fun onCleared() {
        controller?.release()
        controller = null
    }
}
