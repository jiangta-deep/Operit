package com.ai.assistance.operit.ui.features.chat.components.style.input.common

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.ai.assistance.operit.util.AppLogger
import java.io.File

/**
 * 极简录音器：开始录制为 m4a（AAC），结束时返回音频文件与时长。
 */
class VoiceMessageRecorder(private val context: Context) {

    companion object {
        private const val TAG = "VoiceMessageRecorder"
    }

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAt: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (recorder != null) return true
        return try {
            val dir = File(context.cacheDir, "voice_messages")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")

            val newRecorder =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }

            newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            newRecorder.setAudioSamplingRate(44100)
            newRecorder.setAudioEncodingBitRate(96000)
            newRecorder.setOutputFile(file.absolutePath)
            newRecorder.prepare()
            newRecorder.start()

            recorder = newRecorder
            outputFile = file
            startedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            AppLogger.e(TAG, "开始录音失败", e)
            releaseQuietly()
            false
        }
    }

    /** 结束录音，返回音频文件与时长（毫秒）；失败返回 null */
    fun stop(): Pair<File, Long>? {
        val active = recorder
        val file = outputFile
        val duration = System.currentTimeMillis() - startedAt
        recorder = null
        outputFile = null
        if (active == null || file == null) return null
        return try {
            active.stop()
            active.release()
            if (file.exists() && file.length() > 0) file to duration else null
        } catch (e: Exception) {
            AppLogger.e(TAG, "结束录音失败", e)
            releaseQuietly(active)
            file.delete()
            null
        }
    }

    fun cancel() {
        val active = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        releaseQuietly(active)
        file?.delete()
    }

    private fun releaseQuietly(target: MediaRecorder? = recorder) {
        try {
            target?.stop()
        } catch (_: Exception) {
        }
        try {
            target?.release()
        } catch (_: Exception) {
        }
    }
}

/**
 * 按住说话按钮：按下开始录音，松手结束并回调音频文件。
 */
@Composable
fun HoldToTalkButton(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onRecorded: (File, Long) -> Unit,
    onTooShort: () -> Unit = {},
    onPermissionDenied: () -> Unit = {},
) {
    val context = LocalContext.current
    val recorder = remember(context) { VoiceMessageRecorder(context) }
    var pressed by remember { mutableStateOf(false) }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (!granted) onPermissionDenied()
        }

    DisposableEffect(Unit) {
        onDispose { recorder.cancel() }
    }

    Box(
        modifier =
            modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(
                    if (pressed) Color(0xFFE53935) else MaterialTheme.colorScheme.surfaceVariant
                )
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            val granted =
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@detectTapGestures
                            }
                            if (!recorder.start()) return@detectTapGestures
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                            val result = recorder.stop()
                            if (result == null) {
                                onTooShort()
                            } else if (result.second < 600L) {
                                result.first.delete()
                                onTooShort()
                            } else {
                                onRecorded(result.first, result.second)
                            }
                        }
                    )
                },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Mic,
            contentDescription = "按住说话",
            tint = if (pressed) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}
