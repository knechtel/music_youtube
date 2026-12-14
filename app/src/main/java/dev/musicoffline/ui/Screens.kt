package dev.musicoffline.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import dev.musicoffline.data.DownloadJob
import dev.musicoffline.data.EngineState
import dev.musicoffline.data.JobStatus
import dev.musicoffline.data.SearchResult
import dev.musicoffline.data.Track

const val TAB_LIBRARY = 0
const val TAB_SEARCH = 1
const val TAB_DOWNLOADS = 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen(vm: MainViewModel, tab: MutableIntState) {
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val jobs by vm.jobs.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    var showPlayer by remember { mutableStateOf(false) }
    val activeJobs = jobs.count { it.status == JobStatus.QUEUED || it.status == JobStatus.RUNNING }

    Scaffold(
        bottomBar = {
            Column {
                if (player.mediaId != null) {
                    MiniPlayer(player, onClick = { showPlayer = true }, onToggle = vm::togglePlay, onNext = vm::next)
                }
                NavigationBar {
                    NavigationBarItem(
                        selected = tab.intValue == TAB_LIBRARY, onClick = { tab.intValue = TAB_LIBRARY },
                        icon = { Icon(Icons.Default.LibraryMusic, null) }, label = { Text("Biblioteca") },
                    )
                    NavigationBarItem(
                        selected = tab.intValue == TAB_SEARCH, onClick = { tab.intValue = TAB_SEARCH },
                        icon = { Icon(Icons.Default.Search, null) }, label = { Text("Buscar") },
                    )
                    NavigationBarItem(
                        selected = tab.intValue == TAB_DOWNLOADS, onClick = { tab.intValue = TAB_DOWNLOADS },
                        icon = {
                            BadgedBox(badge = { if (activeJobs > 0) Badge { Text("$activeJobs") } }) {
                                Icon(Icons.Default.Download, null)
                            }
                        },
                        label = { Text("Downloads") },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab.intValue) {
                TAB_LIBRARY -> LibraryScreen(vm, tracks, player.mediaId, onGoSearch = { tab.intValue = TAB_SEARCH })
                TAB_SEARCH -> SearchScreen(vm, tracks, jobs)
                TAB_DOWNLOADS -> DownloadsScreen(vm, jobs)
            }
        }
    }

    if (showPlayer && player.mediaId != null) {
        ModalBottomSheet(
            onDismissRequest = { showPlayer = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            FullPlayer(vm, player)
        }
    }
}

// ---------------- Biblioteca ----------------

@Composable
fun LibraryScreen(vm: MainViewModel, tracks: List<Track>, currentId: String?, onGoSearch: () -> Unit) {
    var filter by remember { mutableStateOf("") }
    val shown = remember(tracks, filter) {
        if (filter.isBlank()) tracks
        else tracks.filter { it.title.contains(filter, true) || it.artist.contains(filter, true) }
    }

    if (tracks.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Default.LibraryMusic, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("Nenhuma música ainda", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Busque e baixe músicas, ou compartilhe um link do YouTube com este app. " +
                    "Depois de baixadas, elas tocam sem internet.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onGoSearch) { Text("Buscar músicas") }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = filter, onValueChange = { filter = it },
            placeholder = { Text("Filtrar ${tracks.size} músicas") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (filter.isNotEmpty()) IconButton(onClick = { filter = "" }) { Icon(Icons.Default.Clear, "Limpar") }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { vm.play(shown, 0) }) {
                Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Tocar tudo")
            }
            FilledTonalButton(onClick = { vm.play(shown, 0, shuffle = true) }) {
                Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(4.dp)); Text("Aleatório")
            }
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            itemsIndexed(shown, key = { _, t -> t.id }) { index, track ->
                TrackRow(
                    track, playing = track.id == currentId,
                    onClick = { vm.play(shown, index) },
                    onDelete = { vm.delete(track) },
                )
            }
        }
    }
}

@Composable
fun TrackRow(track: Track, playing: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Thumb(track.thumbPath, 52.dp) },
        headlineContent = {
            Text(
                track.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (playing) FontWeight.Bold else null,
            )
        },
        supportingContent = {
            Text("${track.artist} · ${formatTime(track.durationSec)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Opções") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (confirm) "Confirmar exclusão" else "Excluir") },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = {
                            if (confirm) { menu = false; confirm = false; onDelete() } else confirm = true
                        },
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(
            containerColor = if (playing) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.surface,
        ),
    )
}

// ---------------- Busca ----------------

private val urlRegex = Regex("^https?://\\S+$")

@Composable
fun SearchScreen(vm: MainViewModel, tracks: List<Track>, jobs: List<DownloadJob>) {
    val state by vm.search.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissKeyboard = { keyboard?.hide(); focusManager.clearFocus() }
    val downloadedIds = remember(tracks) { tracks.map { it.id }.toSet() }
    val isUrl = urlRegex.matches(state.query.trim())

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query, onValueChange = vm::onQueryChange,
            placeholder = { Text("Buscar no YouTube ou colar link") },
            leadingIcon = { Icon(if (isUrl) Icons.Default.Link else Icons.Default.Search, null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) IconButton(onClick = { vm.onQueryChange("") }) {
                    Icon(Icons.Default.Clear, "Limpar")
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = if (isUrl) ImeAction.Done else ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = { dismissKeyboard(); vm.runSearch() },
                onDone = { dismissKeyboard() },
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )

        if (isUrl) {
            Button(
                onClick = { vm.downloadUrl(state.query.trim()); vm.onQueryChange(""); dismissKeyboard() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp))
                Text("Baixar áudio deste link (vídeo ou playlist)")
            }
        }

        when {
            state.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.error != null -> Text(
                state.error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp),
            )
            else -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(state.results, key = { it.id }) { r ->
                    val job = jobs.lastOrNull { it.videoId == r.id }
                    SearchRow(r, downloaded = r.id in downloadedIds, job = job, onDownload = { dismissKeyboard(); vm.download(r) })
                }
            }
        }
    }
}

@Composable
fun SearchRow(r: SearchResult, downloaded: Boolean, job: DownloadJob?, onDownload: () -> Unit) {
    val active = job != null && (job.status == JobStatus.QUEUED || job.status == JobStatus.RUNNING)
    ListItem(
        modifier = Modifier.clickable(enabled = !downloaded && !active, onClick = onDownload),
        leadingContent = { Thumb(r.thumbUrl, 64.dp) },
        headlineContent = { Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                listOf(r.channel, if (r.durationSec > 0) formatTime(r.durationSec) else null)
                    .filterNot { it.isNullOrBlank() }.joinToString(" · "),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            when {
                downloaded -> Icon(Icons.Default.CheckCircle, "Baixada", tint = MaterialTheme.colorScheme.primary)
                active -> CircularProgressIndicator(
                    progress = { job!!.progress }, modifier = Modifier.size(28.dp), strokeWidth = 3.dp,
                )
                else -> IconButton(onClick = onDownload) { Icon(Icons.Default.Download, "Baixar") }
            }
        },
    )
}

// ---------------- Downloads ----------------

@Composable
fun DownloadsScreen(vm: MainViewModel, jobs: List<DownloadJob>) {
    val engine by vm.engine.collectAsStateWithLifecycle()
    val running = jobs.any { it.status == JobStatus.RUNNING }

    Column(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Motor de download (yt-dlp)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        when (val e = engine) {
                            EngineState.Initializing -> "Preparando… (a primeira vez demora um pouco)"
                            EngineState.Updating -> "Atualizando…"
                            is EngineState.Ready -> "Pronto · versão ${e.version ?: "?"}"
                            is EngineState.Error -> e.message
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (engine is EngineState.Updating || engine is EngineState.Initializing) {
                    CircularProgressIndicator(Modifier.size(24.dp).padding(2.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = vm.downloader::updateEngine, enabled = !running) {
                        Icon(Icons.Default.Refresh, "Atualizar yt-dlp")
                    }
                }
            }
        }

        if (jobs.isEmpty()) {
            Text(
                "Nenhum download. Use a aba Buscar ou compartilhe um link do YouTube com este app.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            return
        }

        if (jobs.any { it.status !in setOf(JobStatus.QUEUED, JobStatus.RUNNING) }) {
            TextButton(onClick = vm.downloader::clearFinished, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Limpar concluídos")
            }
        }

        LazyColumn {
            items(jobs.reversed(), key = { it.key }) { job ->
                JobRow(
                    job,
                    onCancel = { vm.downloader.cancel(job.key) },
                    onRetry = { vm.downloader.retry(job.key) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun JobRow(job: DownloadJob, onCancel: () -> Unit, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(job.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(4.dp))
            when (job.status) {
                JobStatus.RUNNING -> LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth())
                JobStatus.QUEUED -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> {}
            }
            Text(
                job.message, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = when (job.status) {
                    JobStatus.FAILED -> MaterialTheme.colorScheme.error
                    JobStatus.DONE -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        when (job.status) {
            JobStatus.QUEUED, JobStatus.RUNNING -> IconButton(onClick = onCancel) { Icon(Icons.Default.Close, "Cancelar") }
            JobStatus.FAILED, JobStatus.CANCELED -> IconButton(onClick = onRetry) { Icon(Icons.Default.Refresh, "Tentar de novo") }
            JobStatus.DONE -> Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

// ---------------- Player ----------------

@Composable
fun MiniPlayer(p: PlayerUi, onClick: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.clickable(onClick = onClick)) {
        Column {
            LinearProgressIndicator(
                progress = { if (p.durationMs > 0) p.positionMs.toFloat() / p.durationMs else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(p.artPath, 44.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(
                        p.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onToggle) {
                    Icon(if (p.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Tocar/pausar")
                }
                IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, "Próxima") }
            }
        }
    }
}

@Composable
fun FullPlayer(vm: MainViewModel, p: PlayerUi) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = p.durationMs.coerceAtLeast(1)
    val position = if (dragging) dragValue else p.positionMs.toFloat().coerceIn(0f, duration.toFloat())

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Thumb(p.artPath, 280.dp, Modifier.aspectRatio(1f), corner = 16.dp)
        Spacer(Modifier.height(24.dp))
        Text(
            p.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(p.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        Slider(
            value = position,
            valueRange = 0f..duration.toFloat(),
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { vm.seekTo(dragValue.toLong()); dragging = false },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime((position / 1000).toLong()), style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            Text(formatTime(p.durationMs / 1000), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val active = MaterialTheme.colorScheme.primary
            val inactive = MaterialTheme.colorScheme.onSurfaceVariant
            IconButton(onClick = { vm.toggleShuffle() }) {
                Icon(Icons.Default.Shuffle, "Aleatório", tint = if (p.shuffle) active else inactive)
            }
            IconButton(onClick = { vm.previous() }) { Icon(Icons.Default.SkipPrevious, "Anterior", Modifier.size(36.dp)) }
            FilledIconButton(onClick = { vm.togglePlay() }, modifier = Modifier.size(72.dp)) {
                Icon(
                    if (p.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    "Tocar/pausar", Modifier.size(40.dp),
                )
            }
            IconButton(onClick = { vm.next() }) { Icon(Icons.Default.SkipNext, "Próxima", Modifier.size(36.dp)) }
            IconButton(onClick = { vm.cycleRepeat() }) {
                Icon(
                    if (p.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    "Repetir",
                    tint = if (p.repeatMode == Player.REPEAT_MODE_OFF) inactive else active,
                )
            }
        }
    }
}
