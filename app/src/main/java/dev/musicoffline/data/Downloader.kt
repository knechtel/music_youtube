package dev.musicoffline.data

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.util.UUID

data class SearchResult(
    val id: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val url: String,
) {
    val thumbUrl get() = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
}

enum class JobStatus { QUEUED, RUNNING, DONE, FAILED, CANCELED }

data class DownloadJob(
    val key: String,
    val url: String,
    val label: String,
    val videoId: String?,
    val status: JobStatus = JobStatus.QUEUED,
    val progress: Float = 0f,
    val message: String = "Na fila",
)

sealed interface EngineState {
    data object Initializing : EngineState
    data object Updating : EngineState
    data class Ready(val version: String?) : EngineState
    data class Error(val message: String) : EngineState
}

private const val TAG = "Downloader"
private const val UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000

class Downloader(
    private val context: Context,
    private val library: Library,
    private val scope: CoroutineScope,
) {
    private val ytdl = YoutubeDL.getInstance()
    private val ready = CompletableDeferred<Unit>()
    private val slots = Semaphore(2)          // até 2 downloads simultâneos
    private val prefs = context.getSharedPreferences("downloader", Context.MODE_PRIVATE)

    private val _engine = MutableStateFlow<EngineState>(EngineState.Initializing)
    val engine: StateFlow<EngineState> = _engine.asStateFlow()

    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    fun initialize() {
        scope.launch(Dispatchers.IO) {
            try {
                ytdl.init(context)
            } catch (e: Exception) {
                Log.e(TAG, "init falhou", e)
                _engine.value = EngineState.Error("Falha ao iniciar yt-dlp: ${e.message}")
                ready.completeExceptionally(e)
                return@launch
            }
            // O YouTube muda com frequência; manter o yt-dlp atualizado é o que mantém os downloads funcionando.
            val last = prefs.getLong("lastUpdate", 0)
            if (System.currentTimeMillis() - last > UPDATE_INTERVAL_MS) doUpdate()
            _engine.value = EngineState.Ready(ytdl.versionName(context) ?: ytdl.version(context))
            ready.complete(Unit)
        }
    }

    fun updateEngine() {
        scope.launch(Dispatchers.IO) {
            runCatching { ready.await() }.onFailure { return@launch }
            // não troca o binário do yt-dlp no meio de um download
            if (_jobs.value.any { it.status == JobStatus.RUNNING }) return@launch
            doUpdate()
            _engine.value = EngineState.Ready(ytdl.versionName(context) ?: ytdl.version(context))
        }
    }

    private fun doUpdate() {
        _engine.value = EngineState.Updating
        try {
            ytdl.updateYoutubeDL(context, YoutubeDL.UpdateChannel._STABLE)
            prefs.edit().putLong("lastUpdate", System.currentTimeMillis()).apply()
        } catch (e: Exception) {
            Log.w(TAG, "update falhou", e)
        }
    }

    suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        ready.await()
        val request = YoutubeDLRequest("ytsearch25:$query").apply {
            addOption("--flat-playlist")
            addOption("-J")
        }
        val response = ytdl.execute(request)
        val entries = JSONObject(response.out).optJSONArray("entries") ?: return@withContext emptyList()
        (0 until entries.length()).mapNotNull { i ->
            val e = entries.optJSONObject(i) ?: return@mapNotNull null
            val id = e.optString("id").ifEmpty { return@mapNotNull null }
            SearchResult(
                id = id,
                title = e.optString("title", id),
                channel = e.optString("channel").ifEmpty { e.optString("uploader") },
                durationSec = e.optDouble("duration", 0.0).takeIf { !it.isNaN() }?.toLong() ?: 0L,
                url = "https://www.youtube.com/watch?v=$id",
            )
        }
    }

    fun enqueue(url: String, label: String, videoId: String? = null) {
        if (videoId != null && _jobs.value.any {
                it.videoId == videoId && it.status in setOf(JobStatus.QUEUED, JobStatus.RUNNING)
            }) return
        val job = DownloadJob(UUID.randomUUID().toString(), url, label, videoId)
        _jobs.update { it + job }
        scope.launch(Dispatchers.IO) { slots.withPermit { run(job.key) } }
    }

    fun cancel(key: String) {
        val job = _jobs.value.find { it.key == key } ?: return
        if (job.status == JobStatus.RUNNING) ytdl.destroyProcessById(key)
        if (job.status == JobStatus.QUEUED || job.status == JobStatus.RUNNING) {
            updateJob(key) { it.copy(status = JobStatus.CANCELED, message = "Cancelado") }
        }
    }

    fun retry(key: String) {
        val job = _jobs.value.find { it.key == key } ?: return
        _jobs.update { list -> list.filterNot { it.key == key } }
        enqueue(job.url, job.label, job.videoId)
    }

    fun clearFinished() = _jobs.update { list ->
        list.filter { it.status == JobStatus.QUEUED || it.status == JobStatus.RUNNING }
    }

    private fun updateJob(key: String, f: (DownloadJob) -> DownloadJob) =
        _jobs.update { list -> list.map { if (it.key == key) f(it) else it } }

    private fun statusOf(key: String) = _jobs.value.find { it.key == key }?.status

    private suspend fun run(key: String) {
        try {
            ready.await()
        } catch (e: Exception) {
            updateJob(key) { it.copy(status = JobStatus.FAILED, message = "yt-dlp não iniciou") }
            return
        }
        if (statusOf(key) != JobStatus.QUEUED) return
        val job = _jobs.value.first { it.key == key }
        updateJob(key) { it.copy(status = JobStatus.RUNNING, message = "Iniciando…") }

        val tmp = File(context.cacheDir, "dl/$key").apply { mkdirs() }
        val request = YoutubeDLRequest(job.url).apply {
            // Áudio direto, sem conversão (m4a/opus tocam nativamente no ExoPlayer)
            addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
            addOption("-o", "${tmp.absolutePath}/%(id)s.%(ext)s")
            addOption("--no-playlist")              // links watch?v=..&list=.. baixam só a faixa
            addOption("--write-info-json")
            addOption("--no-write-playlist-metafiles")
            addOption("--ignore-errors")             // em playlists, pula itens indisponíveis
            addOption("--no-mtime")
            addOption("--remote-components", "ejs:github")
        }

        var error: String? = null
        try {
            ytdl.execute(request, key) { progress, _, line ->
                updateJob(key) {
                    it.copy(
                        progress = (progress / 100f).coerceIn(0f, 1f),
                        message = line.removePrefix("[download]").trim().take(80),
                    )
                }
            }
        } catch (e: YoutubeDL.CanceledException) {
            error = "Cancelado"
        } catch (e: Exception) {
            Log.w(TAG, "download falhou", e)
            error = e.message?.lineSequence()?.lastOrNull { it.contains("ERROR") }
                ?.substringAfter("ERROR:")?.trim()
                ?: e.message?.take(200) ?: "Erro desconhecido"
        }

        val imported = if (statusOf(key) == JobStatus.CANCELED) 0 else importFrom(tmp)
        tmp.deleteRecursively()

        updateJob(key) {
            when {
                it.status == JobStatus.CANCELED -> it
                imported > 0 -> it.copy(
                    status = JobStatus.DONE, progress = 1f,
                    message = if (imported == 1) "Concluído" else "$imported faixas baixadas",
                )
                else -> it.copy(status = JobStatus.FAILED, message = error ?: "Nada foi baixado")
            }
        }
    }

    /** Move cada áudio baixado (com seu .info.json) para a biblioteca. */
    private fun importFrom(dir: File): Int {
        var count = 0
        val files = dir.listFiles().orEmpty()
        files.filter { it.name.endsWith(".info.json") }.forEach { infoFile ->
            runCatching {
                val info = JSONObject(infoFile.readText())
                val id = info.getString("id")
                val audio = files.firstOrNull {
                    it.name.startsWith("$id.") && !it.name.endsWith(".json") &&
                        !it.name.endsWith(".part") && !it.name.endsWith(".ytdl")
                } ?: return@runCatching
                val dest = File(library.musicDir, audio.name)
                if (!audio.renameTo(dest)) {
                    audio.copyTo(dest, overwrite = true); audio.delete()
                }
                val thumb = info.optString("thumbnail").takeIf { it.startsWith("http") }?.let { url ->
                    runCatching {
                        val f = File(library.musicDir, "$id.thumb")
                        URL(url).openStream().use { input -> f.outputStream().use { input.copyTo(it) } }
                        f.absolutePath
                    }.getOrNull()
                }
                library.add(
                    Track(
                        id = id,
                        title = info.optString("track").ifEmpty { info.optString("title", id) },
                        artist = info.optString("artist").ifEmpty {
                            info.optString("channel").ifEmpty { info.optString("uploader") }
                        }.removeSuffix(" - Topic"),
                        durationSec = info.optDouble("duration", 0.0).toLong(),
                        filePath = dest.absolutePath,
                        thumbPath = thumb,
                        addedAt = System.currentTimeMillis(),
                    )
                )
                count++
            }.onFailure { Log.w(TAG, "import falhou: ${infoFile.name}", it) }
        }
        return count
    }
}
