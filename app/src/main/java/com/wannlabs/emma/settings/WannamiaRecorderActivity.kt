package com.wannlabs.emma.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.wannlabs.emma.R
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Built-in Wannamia Audio & Voice Recorder:
 * Records high-quality AAC `.m4a` clips directly into on-device storage (`WannamiaRecordings/`),
 * with pause/resume, live elapsed timer, inline playback, share, and delete.
 */
class WannamiaRecorderActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EmmaTheme {
                WannamiaRecorderScreen(onBack = { finish() })
            }
        }
    }

    companion object {
        fun launch(context: Context) {
            val intent = Intent(context, WannamiaRecorderActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }
    }
}

@Composable
private fun WannamiaRecorderScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var isRecording by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var currentFile by remember { mutableStateOf<File?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingPath by remember { mutableStateOf<String?>(null) }
    var listTick by remember { mutableIntStateOf(0) }

    val recordingsDir = remember(ctx) {
        File(
            ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: ctx.filesDir,
            "WannamiaRecordings"
        ).apply { mkdirs() }
    }
    val files = remember(listTick) {
        recordingsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".m4a") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }

    fun stopPlayback() {
        runCatching { player?.stop(); player?.release() }
        player = null
        playingPath = null
    }

    fun startAudioRecording() {
        stopPlayback()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val outFile = File(recordingsDir, "wannamia-$stamp.m4a")
        val mr = runCatching {
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(ctx)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(128_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(outFile.absolutePath)
            r.prepare()
            r.start()
            r
        }.getOrElse { err ->
            Toast.makeText(ctx, "Mic unavailable: ${err.message}", Toast.LENGTH_LONG).show()
            null
        } ?: return

        recorder = mr
        currentFile = outFile
        elapsedSec = 0L
        isRecording = true
        isPaused = false
    }

    fun stopAudioRecording() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        isRecording = false
        isPaused = false
        currentFile?.let {
            Toast.makeText(ctx, "Saved ${it.name}", Toast.LENGTH_SHORT).show()
        }
        currentFile = null
        listTick += 1
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startAudioRecording()
        else Toast.makeText(ctx, "Microphone permission required to record", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(isRecording, isPaused) {
        while (isRecording && !isPaused) {
            delay(1_000L)
            elapsedSec += 1
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            stopPlayback()
        }
    }

    val mins = elapsedSec / 60
    val secs = elapsedSec % 60
    val timerText = String.format(Locale.US, "%02d:%02d", mins, secs)

    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = EmmaColors.TextPrimary)
                }
                Image(
                    painter = painterResource(id = R.drawable.ic_wannlabs_logo),
                    contentDescription = "Wannlabs",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(26.dp).clip(RoundedCornerShape(7.dp))
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wannamia Recorder", color = EmmaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Private on-device AAC voice & memo recorder", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                }
            }

            // Live Recorder Deck
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, if (isRecording) Color(0xFFEF4444) else EmmaColors.Border),
                modifier = Modifier.fillMaxWidth().padding(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (isRecording) Icons.Rounded.FiberManualRecord else Icons.Rounded.Mic,
                            null,
                            tint = if (isRecording && !isPaused) Color(0xFFEF4444) else EmmaColors.Amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isRecording && isPaused -> "PAUSED"
                                isRecording -> "RECORDING"
                                else -> "READY"
                            },
                            color = if (isRecording) Color(0xFFFCA5A5) else EmmaColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = timerText,
                        color = EmmaColors.TextPrimary,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!isRecording) {
                            Button(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                                        PackageManager.PERMISSION_GRANTED
                                    if (granted) startAudioRecording()
                                    else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = Color(0xFF140E0B))
                            ) {
                                Icon(Icons.Rounded.FiberManualRecord, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Start Recording", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(
                                onClick = {
                                    runCatching {
                                        if (isPaused) {
                                            recorder?.resume()
                                            isPaused = false
                                        } else {
                                            recorder?.pause()
                                            isPaused = true
                                        }
                                    }
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.SurfaceElevated, contentColor = EmmaColors.TextPrimary)
                            ) {
                                Icon(if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPaused) "Resume" else "Pause")
                            }
                            Button(
                                onClick = { stopAudioRecording() },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444), contentColor = Color.White)
                            ) {
                                Icon(Icons.Rounded.Stop, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Save & Stop", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Text(
                text = "SAVED RECORDINGS (${files.size})",
                color = EmmaColors.Amber,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
            )

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(files, key = { it.absolutePath }) { file ->
                    val playing = playingPath == file.absolutePath
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, if (playing) EmmaColors.Orange else EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (playing) {
                                    stopPlayback()
                                } else {
                                    stopPlayback()
                                    runCatching {
                                        val mp = MediaPlayer().apply {
                                            setDataSource(file.absolutePath)
                                            setOnCompletionListener { stopPlayback() }
                                            prepare()
                                            start()
                                        }
                                        player = mp
                                        playingPath = file.absolutePath
                                    }
                                }
                            }) {
                                Icon(if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, "Play", tint = EmmaColors.Amber)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, color = EmmaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("${(file.length() / 1024).coerceAtLeast(1)} KB · AAC audio", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                            }
                            IconButton(onClick = {
                                runCatching {
                                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/mp4"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    ctx.startActivity(Intent.createChooser(share, "Share Recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }) {
                                Icon(Icons.Rounded.Share, "Share", tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                if (playing) stopPlayback()
                                file.delete()
                                listTick += 1
                            }) {
                                Icon(Icons.Rounded.Delete, "Delete", tint = EmmaColors.Orange, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}
