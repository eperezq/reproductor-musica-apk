package com.tuusuario.musicplayer

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.compose.AsyncImage
import com.tuusuario.musicplayer.data.LocalMusicScanner
import com.tuusuario.musicplayer.data.PlaylistManager
import com.tuusuario.musicplayer.data.Song
import com.tuusuario.musicplayer.worker.NewMusicWorker
import kotlinx.coroutines.delay
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val workRequest = PeriodicWorkRequestBuilder<NewMusicWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "NewMusicScannerWork",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )

        setContent {
            MusicApp()
        }
    }
}

@Composable
fun MusicApp() {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context).build() }
    val playlistManager = remember { PlaylistManager(context) }

    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var currentSong by remember { mutableStateOf<Song?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var showFullPlayer by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var showSaveDialog by remember { mutableStateOf(false) }

    val permissions = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.READ_MEDIA_AUDIO)
            add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }.toTypedArray()

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        songs = LocalMusicScanner.getAllSongs(context)
        if (songs.isNotEmpty() && currentSong == null) {
            currentSong = songs.first()
        }
    }

    LaunchedEffect(Unit) {
        launcher.launch(permissions)
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            currentPosMs = player.currentPosition
            delay(500)
        }
    }

    fun playSong(song: Song) {
        currentSong = song
        player.setMediaItem(MediaItem.fromUri(song.contentUri))
        player.prepare()
        player.play()
        isPlaying = true
    }

    fun openInYouTube(song: Song) {
        val query = URLEncoder.encode("${song.title} ${song.artist}", "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$query"))
        context.startActivity(intent)
    }

    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    if (showFullPlayer && currentSong != null) {
        NowPlayingScreen(
            song = currentSong!!,
            isPlaying = isPlaying,
            currentPosMs = currentPosMs,
            onBack = { showFullPlayer = false },
            onTogglePlay = {
                if (player.isPlaying) { player.pause(); isPlaying = false }
                else { player.play(); isPlaying = true }
            },
            onSeekDelta = { deltaMs ->
                val target = (player.currentPosition + deltaMs).coerceIn(0L, currentSong!!.durationMs)
                player.seekTo(target)
                currentPosMs = target
            },
            onNext = {
                val idx = songs.indexOf(currentSong)
                if (idx >= 0 && songs.isNotEmpty()) playSong(songs[(idx + 1) % songs.size])
            },
            onPrev = {
                val idx = songs.indexOf(currentSong)
                if (idx >= 0 && songs.isNotEmpty()) playSong(songs[(idx - 1 + songs.size) % songs.size])
            },
            onOpenYouTube = { openInYouTube(currentSong!!) },
            onSaveToList = { showSaveDialog = true }
        )
    } else {
        LibraryScreen(
            songs = songs,
            currentSong = currentSong,
            isPlaying = isPlaying,
            onSelectSong = { playSong(it) },
            onShuffle = { if (songs.isNotEmpty()) playSong(songs.random()) },
            onPlayAll = { if (songs.isNotEmpty()) playSong(songs.first()) },
            onTogglePlay = {
                if (player.isPlaying) { player.pause(); isPlaying = false }
                else { player.play(); isPlaying = true }
            },
            onOpenFullPlayer = { if (currentSong != null) showFullPlayer = true },
            onOpenYouTube = { openInYouTube(it) }
        )
    }

    if (showSaveDialog && currentSong != null) {
        var listName by remember { mutableStateOf("Favoritas") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Guardar en lista") },
            text = {
                OutlinedTextField(
                    value = listName,
                    onValueChange = { listName = it },
                    label = { Text("Nombre de la lista") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val existing = playlistManager.getAllPlaylists()[listName]?.toMutableList() ?: mutableListOf()
                    if (!existing.contains(currentSong!!.id)) existing.add(currentSong!!.id)
                    playlistManager.savePlaylist(listName, existing)
                    showSaveDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
fun LibraryScreen(
    songs: List<Song>,
    currentSong: Song?,
    isPlaying: Boolean,
    onSelectSong: (Song) -> Unit,
    onShuffle: () -> Unit,
    onPlayAll: () -> Unit,
    onTogglePlay: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    onOpenYouTube: (Song) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF141416))
            .padding(top = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text("Para ti", color = Color.Gray, fontSize = 16.sp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Canciones", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Box(Modifier.width(40.dp).height(3.dp).background(Color.White, RoundedCornerShape(2.dp)))
            }
            Text("Listas", color = Color.Gray, fontSize = 16.sp)
            Text("Carpetas", color = Color.Gray, fontSize = 16.sp)
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "${songs.size} Canciones",
            color = Color.LightGray,
            modifier = Modifier.padding(horizontal = 16.dp),
            fontSize = 14.sp
        )
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onShuffle,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                shape = CircleShape,
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Default.Shuffle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Aleatorio", fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = onPlayAll,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                shape = CircleShape,
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Reproducir", fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(songs) { song ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSong(song) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = song.albumArtUri,
                        contentDescription = null,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF2A2A2E)),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            song.title,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "${song.artist} - ${song.album}",
                            color = Color.Gray,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = { onOpenYouTube(song) }) {
                        Icon(Icons.Default.OndemandVideo, contentDescription = "Ver en YouTube", tint = Color(0xFFFF4444))
                    }
                }
            }
        }

        if (currentSong != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1F1F23))
                    .clickable { onOpenFullPlayer() }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = currentSong.albumArtUri,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.DarkGray),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(currentSong.title, color = Color.White, maxLines = 1, fontWeight = FontWeight.Bold)
                    Text(currentSong.artist, color = Color.LightGray, maxLines = 1, fontSize = 12.sp)
                }
                IconButton(onClick = onTogglePlay) {
                    Icon(
                        if (isPlaying) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun NowPlayingScreen(
    song: Song,
    isPlaying: Boolean,
    currentPosMs: Long,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onOpenYouTube: () -> Unit,
    onSaveToList: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF2B4C59), Color(0xFF1B3B48), Color(0xFF0E1D24))
                )
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Volver", tint = Color.White)
            }
            Text("Canción  |  Letras", color = Color.White, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onOpenYouTube) {
                Icon(Icons.Default.OndemandVideo, contentDescription = "Ver en YouTube", tint = Color.White)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Spacer(Modifier.height(4.dp))
                    Text(song.artist, color = Color.LightGray, fontSize = 15.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onSaveToList) {
                        Icon(Icons.Default.FavoriteBorder, contentDescription = "Guardar", tint = Color.White)
                    }
                    IconButton(onClick = onOpenYouTube) {
                        Icon(Icons.Default.PlayCircleOutline, contentDescription = "YouTube", tint = Color.White)
                    }
                    IconButton(onClick = onSaveToList) {
                        Icon(Icons.Default.PlaylistAdd, contentDescription = "Agregar a lista", tint = Color.White)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = { onSeekDelta(-10_000L) }) {
                    Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White)
                }
                Surface(shape = CircleShape, color = Color.White) {
                    Text(
                        text = "${formatTime(currentPosMs)} / ${formatTime(song.durationMs)}",
                        color = Color.Black,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                    )
                }
                IconButton(onClick = { onSeekDelta(10_000L) }) {
                    Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = Color.White)
                }
            }

            Spacer(Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {}) { Icon(Icons.Default.Shuffle, null, tint = Color.White) }
                IconButton(onClick = onPrev) { Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier.size(68.dp).clickable { onTogglePlay() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
                IconButton(onClick = {}) { Icon(Icons.Default.Repeat, null, tint = Color.White) }
            }
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}
