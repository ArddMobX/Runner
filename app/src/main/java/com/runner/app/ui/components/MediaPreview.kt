package com.runner.app.ui.components
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale

import android.media.MediaPlayer
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Что за файл по расширению. От этого зависит, что показывать в строке. */
enum class MediaKind { IMAGE, AUDIO, VIDEO, OTHER }

private val IMAGE_EXTENSIONS = setOf(
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif"
)

private val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "amr", "mid", "midi", "3gp"
)

private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts")

fun mediaKindOf(fileName: String): MediaKind {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    return when (extension) {
        in IMAGE_EXTENSIONS -> MediaKind.IMAGE
        in AUDIO_EXTENSIONS -> MediaKind.AUDIO
        in VIDEO_EXTENSIONS -> MediaKind.VIDEO
        else -> MediaKind.OTHER
    }
}

/**
 * Абсолютный путь к файлу. В FileEntry папка хранится без ведущего слэша,
 * потому что парсер его срезает для читаемости.
 */
val FileEntry.absolutePath: String?
    get() {
        val folderPart = folder?.trim('/').orEmpty()
        return when {
            folderPart.isNotEmpty() -> "/$folderPart/$name"
            name.startsWith("/") -> name
            else -> null
        }
    }

/**
 * Плеер для превью из чата. Держит один MediaPlayer: одновременно играет
 * только один трек, иначе строки с кнопками превратились бы в какофонию.
 */
object AudioPreviewPlayer {

    private var player: MediaPlayer? = null
    private var prepared: Boolean = false

    var activePath by mutableStateOf<String?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    var lastError by mutableStateOf<String?>(null)
        private set

    fun toggle(path: String) {
        if (activePath == path && player != null) {
            if (!prepared) {
                release()
                return
            }
            if (isPlaying) pause() else resume()
            return
        }
        release()
        try {
            val created = MediaPlayer()
            player = created
            prepared = false
            activePath = path
            isPlaying = false
            lastError = null
            created.apply {
                setDataSource(path)
                setOnPreparedListener { mp ->
                    if (player !== mp) return@setOnPreparedListener
                    prepared = true
                    runCatching { mp.start() }
                        .onSuccess { AudioPreviewPlayer.isPlaying = true }
                        .onFailure { err ->
                            AudioPreviewPlayer.lastError = err.localizedMessage ?: "Не удалось воспроизвести файл"
                            release()
                        }
                }
                // Явный получатель обязателен: у самого MediaPlayer есть
                // синтетическое свойство isPlaying без сеттера, и без префикса
                // компилятор ругается «Val cannot be reassigned»
                setOnCompletionListener { mp ->
                    if (player !== mp) return@setOnCompletionListener
                    AudioPreviewPlayer.isPlaying = false
                    AudioPreviewPlayer.activePath = null
                }
                setOnErrorListener { mp, _, _ ->
                    if (player !== mp) return@setOnErrorListener true
                    AudioPreviewPlayer.lastError = "Не удалось воспроизвести файл"
                    release()
                    true
                }
                // Асинхронная подготовка не блокирует UI-поток на больших/удалённых файлах.
                prepareAsync()
            }
        } catch (e: Exception) {
            lastError = e.localizedMessage ?: "Не удалось открыть файл"
            release()
        }
    }

    private fun pause() {
        runCatching { player?.pause() }
        isPlaying = false
    }

    private fun resume() {
        runCatching { player?.start() }
        isPlaying = true
    }

    fun stop() = release()

    private fun release() {
        player?.let { runCatching { it.release() } }
        player = null
        prepared = false
        isPlaying = false
        activePath = null
    }
}

/** Кнопка воспроизведения слева от строки файла. */
@Composable
fun AudioPlayButton(path: String?, enabled: Boolean) {
    val context = LocalContext.current
    val isActive = path != null && AudioPreviewPlayer.activePath == path
    val isPlaying = isActive && AudioPreviewPlayer.isPlaying

    val background by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = MotionTokens.fluidTween(MotionTokens.DurationFast),
        label = "play_background"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            !enabled || path == null -> MaterialTheme.colorScheme.outline
            isActive -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.fluidTween(MotionTokens.DurationFast),
        label = "play_tint"
    )

    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled && path != null) {
                if (path != null) {
                    AudioPreviewPlayer.toggle(path)
                    // Иначе на неудаче кнопка просто молчит и выглядит сломанной
                    AudioPreviewPlayer.lastError?.let { message ->
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Иконка меняется через масштаб, а не подменой: глаз успевает
        // заметить, что состояние переключилось
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (scaleIn(initialScale = 0.7f, animationSpec = MotionTokens.fluidSpring()) +
                        fadeIn(animationSpec = MotionTokens.fluidTween(MotionTokens.DurationMicro))) togetherWith
                        (scaleOut(
                            targetScale = 0.7f,
                            animationSpec = MotionTokens.fluidSpring()
                        ) +
                                fadeOut(animationSpec = MotionTokens.fluidTween(MotionTokens.DurationMicro)))
            },
            label = "play_pause_icon"
        ) { playing ->
            Icon(
                imageVector = if (playing) RunnerIcons.Pause else RunnerIcons.PlayArrow,
                contentDescription = if (playing) "Пауза" else "Воспроизвести",
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Значок типа файла для тех форматов, которые в чате не проиграть. */
@Composable
fun MediaKindBadge(kind: MediaKind) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = when (kind) {
                MediaKind.VIDEO -> RunnerIcons.Videocam
                else -> RunnerIcons.GraphicEq
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp)
        )
    }
}

/**
 * Уменьшенная копия картинки. Декодируем с даунсэмплингом и учётом EXIF-ориентации:
 * полноразмерный снимок с телефона иначе съест память и окажется повёрнут на 90°.
 */
@Composable
fun rememberThumbnail(path: String?, targetSize: Int): ImageBitmap? {
    val context = LocalContext.current
    val state by produceState<ImageBitmap?>(initialValue = null, path, targetSize) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            ImageUtils.decodeOrientedBitmap(context, path, targetSize)?.asImageBitmap()
        }
    }
    return state
}

/** Миниатюра в строке списка. Тап открывает картинку целиком. */
@Composable
fun ImageThumbnail(path: String?) {
    var showFull by remember { mutableStateOf(false) }
    val bitmap = rememberThumbnail(path, targetSize = 160)

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RunnerShapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(enabled = bitmap != null) { showFull = true },
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = RunnerIcons.BrokenImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    if (showFull && path != null) {
        ImageViewerDialog(path = path, onDismiss = { showFull = false })
    }
}

/** Просмотр картинки целиком. */
@Composable
fun ImageViewerDialog(path: String, onDismiss: () -> Unit) {
    val bitmap = rememberThumbnail(path, targetSize = 1440)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f))
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = RunnerIcons.Close,
                        contentDescription = "Закрыть",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RunnerShapes.medium)
                )
            } else {
                Text(
                    text = "Не удалось открыть изображение",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = TypeScale.body,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = path.substringAfterLast('/'),
                color = Color.White.copy(alpha = 0.78f),
                fontSize = TypeScale.caption,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }
}
