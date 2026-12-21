package com.runner.app.ui.components

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.runner.app.data.SelectedFile
import com.runner.app.ui.commands.SlashCommand
import com.runner.app.ui.commands.SlashCommandParser
import com.runner.app.ui.commands.SlashCommands
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.runner.app.ui.theme.GoogleSans
import com.runner.app.ui.theme.MotionSettings
import com.runner.app.ui.theme.MotionTokens
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.Spacing
import com.runner.app.ui.theme.TypeScale
import com.runner.app.ui.theme.accessibleMinHeight
import com.runner.app.ui.theme.accessibleTouchSize
import com.runner.app.ui.theme.bounceClick
import com.runner.app.ui.theme.bounceOnPress
import com.runner.app.util.AppLocale
import com.runner.app.util.DocumentExtractor
import com.runner.app.util.ImageUtils
import com.runner.app.util.StoragePathUtils
import com.runner.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sin

/**
 * Изолированное состояние поля ввода.
 *
 * Хранит TextFieldValue и прикреплённые изображения локально, чтобы изменения текста
 * не вызывали рекомпозицию родительского экрана чата или списка сообщений при каждом нажатии клавиши.
 */
@Stable
class ChatInputState(initialText: String = "") {
    var textFieldValue by mutableStateOf(
        TextFieldValue(
            text = initialText,
            selection = TextRange(initialText.length)
        )
    )

    var selectedImages by mutableStateOf<List<Uri>>(emptyList())

    /** Документы: PDF, DOCX, таблицы, текст и код. */
    var selectedFiles by mutableStateOf<List<SelectedFile>>(emptyList())

    /** Фрагменты из буфера обмена, добавленные через `@clipboard` / `@буфер`. */
    var clipboardSnippets by mutableStateOf<List<ClipboardSnippet>>(emptyList())

    /** Принудительный веб-поиск перед ответом. */
    var webSearch by mutableStateOf(false)

    /** Принудительно включить размышления модели, если провайдер это умеет. */
    var think by mutableStateOf(false)

    val text: String
        get() = textFieldValue.text

    fun setText(newText: String) {
        textFieldValue = TextFieldValue(
            text = newText,
            selection = TextRange(newText.length)
        )
    }

    fun addImages(uris: List<Uri>) {
        selectedImages = (selectedImages + uris).distinct().take(10)
    }

    fun removeImage(uri: Uri) {
        selectedImages = selectedImages.filter { it != uri }
    }

    fun addFiles(files: List<SelectedFile>) {
        selectedFiles = (selectedFiles + files).distinctBy { it.uri }.take(5)
    }

    fun removeFile(file: SelectedFile) {
        selectedFiles = selectedFiles.filter { it.uri != file.uri }
    }

    fun addClipboardSnippet(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (clipboardSnippets.any { it.text == clean }) return
        clipboardSnippets = (clipboardSnippets + ClipboardSnippet(text = clean)).take(3)
    }

    fun removeClipboardSnippet(id: String) {
        clipboardSnippets = clipboardSnippets.filterNot { it.id == id }
    }

    fun clear() {
        textFieldValue = TextFieldValue("")
        selectedImages = emptyList()
        selectedFiles = emptyList()
        clipboardSnippets = emptyList()
    }
}

private val ChatInputStateSaver = listSaver<ChatInputState, Any>(
    save = { state ->
        listOf(
            state.text,
            state.webSearch,
            state.think,
            ArrayList(state.selectedImages.map { it.toString() }),
            ArrayList(state.clipboardSnippets.map { it.text })
        )
    },
    restore = { saved ->
        ChatInputState(saved.getOrNull(0) as? String ?: "").apply {
            webSearch = saved.getOrNull(1) as? Boolean ?: false
            think = saved.getOrNull(2) as? Boolean ?: false
            @Suppress("UNCHECKED_CAST")
            val uriStrings = saved.getOrNull(3) as? List<String> ?: emptyList()
            selectedImages = uriStrings.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            @Suppress("UNCHECKED_CAST")
            val clipTexts = saved.getOrNull(4) as? List<String> ?: emptyList()
            clipboardSnippets = clipTexts.map { ClipboardSnippet(text = it) }
        }
    }
)

@Composable
fun rememberChatInputState(initialText: String = ""): ChatInputState =
    rememberSaveable(saver = ChatInputStateSaver) { ChatInputState(initialText) }

/**
 * Полностью изолированный компонент панели ввода сообщений.
 *
 * 1. Локальный стейт ввода (не триггерит ререндер списка сообщений и родительского экрана).
 * 2. Кнопка «+»: быстрое прикрепление фото из галереи (Vision).
 * 3. Голосовой ввод речи через системный SpeechRecognizer (STT).
 * 4. Идеальное геометрическое выравнивание кнопки «+», поля ввода и микрофона.
 * 5. Многострочный ввод: Enter переносит строку (до 5 строк со скроллом),
 *    отправка — только кнопкой справа, imeAction = None.
 */
@Composable
fun ChatInputBar(
    inputState: ChatInputState,
    isRunning: Boolean,
    isListening: Boolean = false,
    rmsLevel: Float = 0f,
    sendOnEnter: Boolean = false,
    /** Возвращает true, если отправка принята и черновик можно очистить. */
    onSend: (String, List<Uri>, List<SelectedFile>) -> Boolean,
    /** Необязательный обработчик очереди, пока агент занят текущим ходом. */
    onQueue: ((String, List<Uri>, List<SelectedFile>) -> Boolean)? = null,
    onStop: () -> Unit,
    /** Встроенные и свои команды. Свои приходят из Room и меняются на лету. */
    commands: List<SlashCommand> = SlashCommands.all,
    /** Возвращает true, если команда выполнена и текст можно очистить. */
    onCommand: ((SlashCommand, String) -> Boolean)? = null,
    /** Рабочая директория для быстрого поиска файлов по триггеру `@` и чипа папки. */
    workingDir: String = "",
    /** Автономный режим в выбранной рабочей папке. */
    autoApproveInWorkingDir: Boolean = false,
    /** Открытие шторки выбора рабочей папки прямо из нижней панели композера. */
    onOpenFolderSheet: (() -> Unit)? = null,
    onStartListening: (() -> Unit)? = null,
    onStopListening: (() -> Unit)? = null,
    onCancelListening: (() -> Unit)? = null,
    placeholder: String? = null,
    isLiveMode: Boolean = false,
    /** Внешнее состояние кнопки «Думать» (при синхронизации с Reasoning Effort модели). */
    thinkActiveOverride: Boolean? = null,
    onToggleThinkOverride: (() -> Unit)? = null,
    onLongClickThink: (() -> Unit)? = null,
    thinkMenu: (@Composable () -> Unit)? = null,
    /** Включает объёмные живые сугробики на верхнем крае поля ввода. */
    winterThemeActive: Boolean = false,
    /** Счётчик отправок для мягкого встряхивания сугробиков. */
    winterSendPulse: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    fun clearFocusAndHideIme() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val selectedImages = inputState.selectedImages
    val selectedFiles = inputState.selectedFiles
    val clipboardSnippets = inputState.clipboardSnippets
    val hasTypedText by remember(inputState) {
        derivedStateOf { inputState.text.isNotBlank() }
    }
    val hasContent = hasTypedText ||
            selectedImages.isNotEmpty() ||
            selectedFiles.isNotEmpty() ||
            clipboardSnippets.isNotEmpty()
    val allowInputWhileRunning = onQueue != null
    val controlsEnabled = !isRunning || allowInputWhileRunning
    val canSend = canSendMessage(hasContent = hasContent, isRunning = isRunning, isListening = isListening)
    val canQueue = canQueueMessage(
        hasContent = hasContent,
        isRunning = isRunning,
        isListening = isListening,
        allowQueue = allowInputWhileRunning
    )
    var isFocused by remember { mutableStateOf(false) }
    val paletteCommands by remember(inputState, commands, onCommand != null) {
        derivedStateOf {
            val currentText = inputState.text
            if (onCommand == null || !currentText.startsWith("/")) {
                emptyList()
            } else {
                SlashCommandParser.paletteMatches(currentText, commands)
            }
        }
    }
    val activeMention by remember(inputState, commands, onCommand != null) {
        derivedStateOf {
            val current = inputState.textFieldValue
            if (paletteCommands.isEmpty() && current.text.contains('@')) {
                MentionParser.findActiveMention(current.text, current.selection.end)
            } else {
                null
            }
        }
    }
    var mentionFiles by remember { mutableStateOf<List<WorkspaceMentionEntry>>(emptyList()) }
    LaunchedEffect(activeMention?.query, workingDir) {
        val mention = activeMention
        if (mention == null) {
            mentionFiles = emptyList()
            return@LaunchedEffect
        }
        delay(60)
        mentionFiles = withContext(Dispatchers.IO) {
            MentionParser.scanWorkspaceMentions(workingDir, mention.query)
        }
    }
    val showClipboardMention = activeMention?.let { MentionParser.matchesClipboardMention(it.query) } == true
    val showMentionPalette = activeMention != null && (showClipboardMention || mentionFiles.isNotEmpty())

    var showAttachMenu by remember { mutableStateOf(false) }
    var previewImageIndex by remember { mutableStateOf<Int?>(null) }
    var currentCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var currentCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val attachAction = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        showAttachMenu = true
    }

    // Лаунчер галереи (фото): выбор существующих изображений
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            inputState.addImages(uris)
        }
    }

    // Документы: системный пикер отдаёт content:// URI. Сразу проверяем
    // формат и размер, чтобы не тащить в чат заведомо нечитаемый файл.
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val accepted = mutableListOf<SelectedFile>()
        val acceptedImages = mutableListOf<Uri>()
        var rejected = 0
        uris.forEach { uri ->
            val file = DocumentExtractor.readMeta(context, uri)
            if (file != null && com.runner.app.util.ImageUtils.isImageFile(file.name, file.mime)) {
                acceptedImages += uri
                return@forEach
            }
            if (file == null) {
                rejected++
                return@forEach
            }
            val tooBig = file.sizeBytes > DocumentExtractor.MAX_FILE_BYTES
            if (tooBig || !DocumentExtractor.isSupported(file.name, file.mime)) {
                rejected++
            } else {
                accepted += file
            }
        }
        if (acceptedImages.isNotEmpty()) {
            inputState.addImages(acceptedImages)
        }
        if (accepted.isNotEmpty()) {
            inputState.addFiles(accepted)
        }
        if (rejected > 0) {
            Toast.makeText(
                context,
                tr(
                    "Пропущено файлов: $rejected. Поддерживаются изображения, PDF, DOCX, XLSX, PPTX, текст и код до 25 МБ.",
                    "Skipped $rejected ${if (rejected == 1) "file" else "files"}. Supported: images, PDF, DOCX, XLSX, PPTX, text, and code up to 25 MB."
                ),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Лаунчер камеры: запускает системную камеру и сохраняет результат во временный файл
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val savedUri = currentCameraUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val savedFile = currentCameraPath?.let { File(it) }
        if (success && savedUri != null) {
            if (savedFile == null || (savedFile.exists() && savedFile.length() > 0L)) {
                inputState.addImages(listOf(savedUri))
            } else {
                savedFile.delete()
            }
        } else {
            savedFile?.delete()
        }
        currentCameraUriString = null
        currentCameraPath = null
    }

    fun launchCamera() {
        var photoFile: File? = null
        try {
            val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
            photoFile = File(cameraDir, "photo_${System.currentTimeMillis()}.jpg")
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, photoFile)
            currentCameraUriString = uri.toString()
            currentCameraPath = photoFile.absolutePath
            clearFocusAndHideIme()
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            photoFile?.delete()
            currentCameraUriString = null
            currentCameraPath = null
            Toast.makeText(
                context,
                tr("Не удалось открыть камеру: ${e.localizedMessage}", "Couldn't open camera: ${e.localizedMessage}"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    var voiceLocked by remember { mutableStateOf(false) }
    var voiceDraftBackup by remember { mutableStateOf("") }
    var voiceDragX by remember { mutableFloatStateOf(0f) }
    var voiceDragY by remember { mutableFloatStateOf(0f) }
    var voiceElapsedSec by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val cancelThresholdPx = remember(density) { with(density) { 84.dp.toPx() } }
    val lockThresholdPx = remember(density) { with(density) { 68.dp.toPx() } }

    LaunchedEffect(isListening) {
        if (isListening) {
            voiceElapsedSec = 0
            while (true) {
                delay(1000L)
                voiceElapsedSec++
            }
        } else {
            voiceLocked = false
            voiceDragX = 0f
            voiceDragY = 0f
            voiceElapsedSec = 0
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            voiceDraftBackup = inputState.text
            voiceLocked = true
            onStartListening?.invoke()
        } else {
            Toast.makeText(
                context,
                tr("Для голосового ввода нужен доступ к микрофону", "Microphone permission is required for voice input"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val borderColor by animateColorAsState(
        targetValue = when {
            isRunning -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
            isListening -> MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
            isFocused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            isLiveMode -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else -> Color.Transparent
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "input_border"
    )
    val hasAttachments = selectedImages.isNotEmpty() ||
            selectedFiles.isNotEmpty() ||
            clipboardSnippets.isNotEmpty()

    /**
     * Выполняет команду через экран чата. Возвращает true, если текст можно
     * очистить. Изображения при этом остаются: команда не отправляет сообщение.
     */
    fun executeCommand(command: SlashCommand, args: String) {
        val handler = onCommand ?: return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (handler(command, args)) {
            inputState.setText("")
            focusManager.clearFocus()
        }
    }

    fun pickPaletteCommand(command: SlashCommand) {
        if (isRunning && !command.availableWhileRunning) {
            executeCommand(command, "")
            return
        }
        if (command.takesArgs) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            inputState.setText("${command.invocation} ")
            focusRequester.requestFocus()
        } else {
            executeCommand(command, "")
        }
    }

    fun pickClipboardMention() {
        val mention = activeMention ?: return
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = manager?.primaryClip
        val clipText = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        } else {
            ""
        }
        if (clipText.isEmpty()) {
            Toast.makeText(context, tr("Буфер обмена пуст", "Clipboard is empty"), Toast.LENGTH_SHORT).show()
            return
        }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val (updatedText, cursor) = MentionParser.replaceMention(inputState.text, mention, "")
        inputState.textFieldValue = TextFieldValue(updatedText, TextRange(cursor))
        inputState.addClipboardSnippet(clipText)
    }

    fun pickWorkspaceMention(entry: WorkspaceMentionEntry) {
        val mention = activeMention ?: return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val file = File(entry.path)
        when {
            !entry.isDirectory && file.isFile && com.runner.app.util.ImageUtils.isImageFile(entry.name) -> {
                val (updatedText, cursor) = MentionParser.replaceMention(inputState.text, mention, "")
                inputState.textFieldValue = TextFieldValue(updatedText, TextRange(cursor))
                inputState.addImages(listOf(Uri.fromFile(file)))
            }
            !entry.isDirectory && file.isFile &&
                    DocumentExtractor.isSupported(entry.name, "") &&
                    entry.sizeBytes <= DocumentExtractor.MAX_FILE_BYTES -> {
                val (updatedText, cursor) = MentionParser.replaceMention(inputState.text, mention, "")
                inputState.textFieldValue = TextFieldValue(updatedText, TextRange(cursor))
                inputState.addFiles(
                    listOf(
                        SelectedFile(
                            uri = Uri.fromFile(file),
                            name = entry.name,
                            mime = "",
                            sizeBytes = entry.sizeBytes
                        )
                    )
                )
            }
            else -> {
                val insertion = if (entry.isDirectory) "${entry.relativePath}/ " else "${entry.relativePath} "
                val (updatedText, cursor) = MentionParser.replaceMention(inputState.text, mention, insertion)
                inputState.textFieldValue = TextFieldValue(updatedText, TextRange(cursor))
            }
        }
    }

    fun handleSend() {
        val trimmed = inputState.text.trim()
        val images = inputState.selectedImages
        val files = inputState.selectedFiles
        val clips = inputState.clipboardSnippets

        // Команда перехватывается до отправки. Неизвестный слэш остаётся
        // обычным текстом, чтобы пути вида /storage/... не ломались.
        if (onCommand != null && trimmed.startsWith("/")) {
            val parsed = SlashCommandParser.parse(trimmed, commands)
            if (parsed != null) {
                executeCommand(parsed.command, parsed.args)
                return
            }

            // Неполное имя без пробелов: Enter не отправляет его модели.
            // Если подходит одна команда, выполняем её, иначе просим уточнить.
            if (trimmed.none { it.isWhitespace() }) {
                val partial = SlashCommandParser.paletteMatches(trimmed, commands)
                if (partial.size == 1) {
                    executeCommand(partial.first(), "")
                    return
                }
                if (partial.size > 1) {
                    Toast.makeText(
                        context,
                        tr("Уточните команду или выберите её из списка", "Specify a command or pick one from the list"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return
                }
            }
        }

        val composedPrompt = MentionParser.composePromptWithClipboard(trimmed, clips)
        if (composedPrompt.isNotEmpty() || images.isNotEmpty() || files.isNotEmpty()) {
            if (!isRunning) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (onSend(composedPrompt, images, files)) {
                    inputState.clear()
                }
            } else if (onQueue != null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (onQueue(composedPrompt, images, files)) {
                    inputState.clear()
                }
            }
        }
    }

    fun startVoiceHold(): Boolean {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            clearFocusAndHideIme()
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return false
        }
        val starter = onStartListening ?: return false
        voiceDraftBackup = inputState.text
        voiceLocked = false
        voiceDragX = 0f
        voiceDragY = 0f
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        starter()
        return true
    }

    fun finishVoiceSession() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        voiceLocked = false
        voiceDragX = 0f
        voiceDragY = 0f
        onStopListening?.invoke()
    }

    fun cancelVoiceSession() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        voiceLocked = false
        voiceDragX = 0f
        voiceDragY = 0f
        inputState.setText(voiceDraftBackup)
        (onCancelListening ?: onStopListening)?.invoke()
    }

    fun lockVoiceSession() {
        if (!voiceLocked) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        voiceLocked = true
        voiceDragX = 0f
        voiceDragY = 0f
    }

    fun handleMicClick() {
        if (isListening) {
            finishVoiceSession()
        } else if (startVoiceHold()) {
            voiceLocked = true
        }
    }

    fun handleStop() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onStop()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)
    ) {
        var lastPaletteCommands by remember { mutableStateOf(paletteCommands) }
        if (paletteCommands.isNotEmpty()) {
            lastPaletteCommands = paletteCommands
        }
        AnimatedVisibility(
            visible = paletteCommands.isNotEmpty(),
            enter = MotionTokens.expandSectionEnter(expandFrom = Alignment.Bottom),
            exit = MotionTokens.expandSectionExit(shrinkTowards = Alignment.Bottom)
        ) {
            SlashCommandPalette(
                commands = lastPaletteCommands,
                isRunning = isRunning,
                onPick = { pickPaletteCommand(it) },
                modifier = Modifier.padding(bottom = 7.dp)
            )
        }

        AnimatedVisibility(
            visible = paletteCommands.isEmpty() && showMentionPalette,
            enter = MotionTokens.expandSectionEnter(expandFrom = Alignment.Bottom),
            exit = MotionTokens.expandSectionExit(shrinkTowards = Alignment.Bottom)
        ) {
            MentionPalette(
                showClipboard = showClipboardMention,
                entries = mentionFiles,
                workingDir = workingDir,
                onPickClipboard = { pickClipboardMention() },
                onPickEntry = { pickWorkspaceMention(it) },
                modifier = Modifier.padding(bottom = 7.dp)
            )
        }

        AnimatedVisibility(
            visible = isListening,
            enter = MotionTokens.expandSectionEnter(expandFrom = Alignment.Bottom),
            exit = MotionTokens.expandSectionExit(shrinkTowards = Alignment.Bottom)
        ) {
            val cancelProgress = if (cancelThresholdPx > 0f) {
                (-voiceDragX / cancelThresholdPx).coerceIn(0f, 1f)
            } else {
                0f
            }
            val lockProgress = if (lockThresholdPx > 0f) {
                (-voiceDragY / lockThresholdPx).coerceIn(0f, 1f)
            } else {
                0f
            }
            VoiceRecordingBar(
                elapsedSec = voiceElapsedSec,
                rmsLevel = rmsLevel,
                isLocked = voiceLocked,
                cancelProgress = cancelProgress,
                lockProgress = lockProgress,
                onCancel = { cancelVoiceSession() },
                onDone = { finishVoiceSession() },
                modifier = Modifier.padding(bottom = 7.dp)
            )
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (winterThemeActive) 7.dp else 0.dp)
                    .clip(RunnerShapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f))
                    .border(
                        BorderStroke(0.8.dp, borderColor),
                        RunnerShapes.extraLarge
                    )
                    .winterFrostCorners(
                        enabled = winterThemeActive,
                        cornerRadius = 28.dp,
                        corners = FrostCorners.BOTTOM,
                        intensity = 0.90f
                    )
            ) {
            // Прикреплённые фото, файлы и фрагменты буфера — внутри верхней зоны композера
            AnimatedVisibility(
                visible = selectedImages.isNotEmpty(),
                enter = MotionTokens.expandSectionEnter(expandFrom = Alignment.Bottom),
                exit = MotionTokens.expandSectionExit(shrinkTowards = Alignment.Bottom)
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(selectedImages) { index, uri ->
                        SelectedImageThumbnail(
                            uri = uri,
                            onPreview = { previewImageIndex = index },
                            onRemove = { inputState.removeImage(uri) }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = selectedFiles.isNotEmpty(),
                enter = MotionTokens.expandSectionEnter(expandFrom = Alignment.Bottom),
                exit = MotionTokens.expandSectionExit(shrinkTowards = Alignment.Bottom)
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = if (selectedImages.isNotEmpty()) 6.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(selectedFiles, key = { it.uri.toString() }) { file ->
                        SelectedFileChip(
                            file = file,
                            onRemove = { inputState.removeFile(file) }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = clipboardSnippets.isNotEmpty(),
                enter = MotionTokens.expandSectionEnter(expandFrom = Alignment.Bottom),
                exit = MotionTokens.expandSectionExit(shrinkTowards = Alignment.Bottom)
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = if (selectedImages.isNotEmpty() || selectedFiles.isNotEmpty()) 6.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(clipboardSnippets, key = { it.id }) { snippet ->
                        SelectedClipboardChip(
                            snippet = snippet,
                            onRemove = { inputState.removeClipboardSnippet(snippet.id) }
                        )
                    }
                }
            }

            // Изолированное полноширинное поле ввода: при печати перекомпонуется только
            // сам текстовый узел, без перерисовки чипов, вложений и кнопок вокруг.
            ComposerTextField(
                inputState = inputState,
                placeholderText = when {
                    isListening -> tr("Слушаю речь…", "Listening…")
                    isRunning && allowInputWhileRunning -> tr("Следующее сообщение (встанет в очередь)…", "Follow-up message (will be queued)…")
                    else -> placeholder ?: tr("Задать задачу…", "Ask anything…")
                },
                isListening = isListening,
                hasAttachments = hasAttachments,
                sendOnEnter = sendOnEnter,
                focusRequester = focusRequester,
                onFocusChanged = { isFocused = it },
                canSubmitNow = {
                    val currentText = inputState.text
                    val contentPresent = currentText.isNotBlank() ||
                            inputState.selectedImages.isNotEmpty() ||
                            inputState.selectedFiles.isNotEmpty() ||
                            inputState.clipboardSnippets.isNotEmpty()
                    canSubmitOnEnter(
                        rawText = currentText,
                        hasContent = contentPresent,
                        isRunning = isRunning,
                        isListening = isListening,
                        hasCommandHandler = onCommand != null,
                        commands = commands
                    ) || canQueueMessage(
                        hasContent = contentPresent,
                        isRunning = isRunning,
                        isListening = isListening,
                        allowQueue = allowInputWhileRunning
                    )
                },
                onSubmit = { handleSend() }
            )

            // Нижний док инструментов: «+», переключатели режимов, рабочая папка — и справа отправка/голос
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier.size(accessibleTouchSize(36.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(accessibleTouchSize(36.dp))
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f))
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    if (!controlsEnabled) {
                                        disabled()
                                    } else {
                                        onClick(label = tr("Прикрепить файл", "Attach file")) {
                                            attachAction()
                                            true
                                        }
                                    }
                                }
                                .bounceClick(enabled = controlsEnabled, scaleDown = 0.90f) {
                                    attachAction()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Add,
                                contentDescription = tr("Прикрепить файл, фото или сделать снимок", "Attach a file, photo, or take a picture"),
                                tint = if (controlsEnabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    InputModeChip(
                        label = tr("Поиск", "Search"),
                        icon = RunnerIcons.Search,
                        active = inputState.webSearch,
                        enabled = controlsEnabled,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            inputState.webSearch = !inputState.webSearch
                        }
                    )

                    Box {
                        InputModeChip(
                            label = tr("Думать", "Think"),
                            icon = RunnerIcons.Lightbulb,
                            active = thinkActiveOverride ?: inputState.think,
                            enabled = controlsEnabled,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (onToggleThinkOverride != null) {
                                    onToggleThinkOverride()
                                } else {
                                    inputState.think = !inputState.think
                                }
                            },
                            onLongClick = onLongClickThink?.let { handler ->
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    handler()
                                }
                            }
                        )
                        thinkMenu?.invoke()
                    }

                    AnimatedVisibility(
                        visible = !isLiveMode && onOpenFolderSheet != null,
                        enter = if (MotionSettings.enabled) {
                            fadeIn(MotionTokens.effectsFast()) + expandHorizontally(MotionTokens.spatialFast())
                        } else {
                            EnterTransition.None
                        },
                        exit = if (MotionSettings.enabled) {
                            fadeOut(MotionTokens.effectsFast()) + shrinkHorizontally(MotionTokens.spatialFast())
                        } else {
                            ExitTransition.None
                        }
                    ) {
                        if (onOpenFolderSheet != null) {
                            ComposerFolderChip(
                                workingDir = workingDir,
                                autoApprove = autoApproveInWorkingDir,
                                enabled = controlsEnabled,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenFolderSheet()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                AnimatedVisibility(
                    visible = canQueue,
                    enter = if (MotionSettings.enabled) {
                        scaleIn(initialScale = 0.72f, animationSpec = MotionTokens.spatialFast()) +
                            fadeIn(MotionTokens.effectsFast()) +
                            expandHorizontally(MotionTokens.spatialFast())
                    } else {
                        EnterTransition.None
                    },
                    exit = if (MotionSettings.enabled) {
                        scaleOut(targetScale = 0.72f, animationSpec = MotionTokens.spatialFast()) +
                            fadeOut(MotionTokens.effectsFast()) +
                            shrinkHorizontally(MotionTokens.spatialFast())
                    } else {
                        ExitTransition.None
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        QueueSendButton(onClick = { handleSend() })
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                }

                SendMicStopButton(
                    isRunning = isRunning,
                    canSend = canSend,
                    isListening = isListening,
                    rmsLevel = rmsLevel,
                    voiceLocked = voiceLocked,
                    voiceDragX = voiceDragX,
                    voiceDragY = voiceDragY,
                    cancelThresholdPx = cancelThresholdPx,
                    lockThresholdPx = lockThresholdPx,
                    onSend = { handleSend() },
                    onStop = { handleStop() },
                    onMicClick = { handleMicClick() },
                    onVoiceHoldStart = { startVoiceHold() },
                    onVoiceDrag = { dx, dy ->
                        voiceDragX = dx
                        voiceDragY = dy
                    },
                    onVoiceLock = { lockVoiceSession() },
                    onVoiceCancel = { cancelVoiceSession() },
                    onVoiceFinish = { finishVoiceSession() }
                )
            }
            }

            if (winterThemeActive) {
                ComposerSnowCapOverlay(
                    enabled = true,
                    textLengthProvider = { inputState.textFieldValue.text.length },
                    sendPulse = winterSendPulse,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .align(Alignment.TopCenter)
                )
            }
        }
    }

    if (showAttachMenu) {
        AttachmentPickerSheet(
            onPickGallery = {
                showAttachMenu = false
                clearFocusAndHideIme()
                imagePickerLauncher.launch("image/*")
            },
            onLaunchCamera = {
                showAttachMenu = false
                launchCamera()
            },
            onPickFile = {
                showAttachMenu = false
                clearFocusAndHideIme()
                filePickerLauncher.launch(arrayOf("*/*"))
            },
            onDismiss = { showAttachMenu = false }
        )
    }

    previewImageIndex?.let { idx ->
        if (selectedImages.isNotEmpty()) {
            ImageLightboxDialog(
                imagePaths = selectedImages.map { it.toString() },
                initialIndex = idx.coerceIn(0, selectedImages.lastIndex),
                onDismiss = { previewImageIndex = null }
            )
        } else {
            previewImageIndex = null
        }
    }
}

/**
 * Изолированный текстовый ввод композера в стандарте Gemini / ChatGPT:
 * - единый шрифт `GoogleSans` (16 sp, lineHeight 23 sp) для текста и плейсхолдера — при вводе
 *   первой буквы не меняется шрифт и не прыгает базовая линия;
 * - отступы внутри `decorationBox` и `minHeight = 46.dp` — кликабельна вся верхняя область поля;
 * - выделение текста и курсор в акценте текущей темы;
 * - мгновенный отклик без лишних рекомпозиций и без пружинного отскока при переносе строк.
 */
@Composable
private fun ComposerTextField(
    inputState: ChatInputState,
    placeholderText: String,
    isListening: Boolean,
    hasAttachments: Boolean,
    sendOnEnter: Boolean,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    canSubmitNow: () -> Boolean,
    onSubmit: () -> Unit
) {
    val textValue = inputState.textFieldValue
    val primary = MaterialTheme.colorScheme.primary
    val inputTextStyle = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = GoogleSans,
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp
    )
    val selectionColors = remember(primary) {
        TextSelectionColors(
            handleColor = primary,
            backgroundColor = primary.copy(alpha = 0.28f)
        )
    }

    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
        BasicTextField(
            value = textValue,
            onValueChange = { inputState.textFieldValue = it },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { onFocusChanged(it.isFocused) }
                .onKeyEvent { keyEvent ->
                    if (sendOnEnter && keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Enter && !keyEvent.isShiftPressed) {
                        if (canSubmitNow()) {
                            onSubmit()
                        }
                        true
                    } else {
                        false
                    }
                },
            textStyle = inputTextStyle,
            maxLines = 6,
            minLines = 1,
            cursorBrush = SolidColor(primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                autoCorrect = true,
                keyboardType = KeyboardType.Text,
                imeAction = if (sendOnEnter) ImeAction.Send else ImeAction.Default
            ),
            keyboardActions = KeyboardActions(
                onSend = {
                    if (sendOnEnter && canSubmitNow()) {
                        onSubmit()
                    }
                }
            ),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (hasAttachments) 40.dp else 46.dp)
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = if (hasAttachments) 8.dp else 12.dp,
                            bottom = 8.dp
                        ),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (textValue.text.isEmpty()) {
                        Text(
                            text = placeholderText,
                            style = inputTextStyle,
                            color = if (isListening) {
                                primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        )
    }
}

/** Современная нижняя шторка выбора вложений с 3 крупными плитками в один ряд. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttachmentPickerSheet(
    onPickGallery: () -> Unit,
    onLaunchCamera: () -> Unit,
    onPickFile: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RunnerShapes.sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 22.dp)
        ) {
            Text(
                text = tr("Прикрепить", "Attach"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.headline,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AttachmentTile(
                    icon = RunnerIcons.Image,
                    label = tr("Галерея", "Gallery"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPickGallery()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachmentTile(
                    icon = RunnerIcons.CameraAlt,
                    label = tr("Камера", "Camera"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLaunchCamera()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachmentTile(
                    icon = RunnerIcons.Article,
                    label = tr("Файл", "File"),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPickFile()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = tr(
                    "Изображения, PDF, DOCX, XLSX, PPTX, текст и код до 25 МБ",
                    "Images, PDF, DOCX, XLSX, PPTX, text, and code up to 25 MB"
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                fontSize = TypeScale.micro,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun AttachmentTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
        modifier = modifier.height(102.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/** Короткая подпись рабочей папки для нижнего дока композера. */
internal fun formatComposerFolderLabel(workingDir: String): String {
    if (workingDir.isBlank()) return tr("Память", "Storage")
    val display = StoragePathUtils.getFolderDisplayName(workingDir)
    return if (display == "Вся память" || display == "All storage") tr("Память", "Storage") else display
}

@Composable
private fun ComposerFolderChip(
    workingDir: String,
    autoApprove: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val isEnglish = AppLocale.isEnglish
    val hasCustomFolder = workingDir.isNotBlank()
    val label = remember(workingDir, isEnglish) { formatComposerFolderLabel(workingDir) }
    val background by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.25f)
            hasCustomFolder -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "folder_chip_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            hasCustomFolder -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "folder_chip_fg"
    )
    val icon = when {
        hasCustomFolder && autoApprove -> RunnerIcons.FolderSpecial
        hasCustomFolder -> RunnerIcons.Folder
        else -> RunnerIcons.FolderOpen
    }

    Row(
        modifier = Modifier
            .heightIn(min = accessibleMinHeight())
            .clip(RunnerShapes.pill)
            .background(background)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = 9.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tr("Рабочая папка", "Working folder"),
            tint = contentColor,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = TypeScale.caption,
            fontWeight = if (hasCustomFolder) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 112.dp)
        )
        Spacer(modifier = Modifier.width(1.dp))
        Icon(
            imageVector = RunnerIcons.KeyboardArrowDown,
            contentDescription = null,
            tint = contentColor.copy(alpha = 0.72f),
            modifier = Modifier.size(14.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InputModeChip(
    label: String,
    icon: ImageVector,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    // Material 3 Expressive: активный переключатель мягко меняет радиус с пилюли на скруглённый чип
    val cornerRadius by animateDpAsState(
        targetValue = if (active) 11.dp else 20.dp,
        animationSpec = MotionTokens.spatialFast(),
        label = "mode_chip_radius"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val background by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.25f)
            active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "mode_chip_background"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            active -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "mode_chip_content"
    )
    val chipInteractionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .heightIn(min = accessibleMinHeight())
            .bounceOnPress(chipInteractionSource, enabled = enabled, scaleDown = 0.94f)
            .clip(shape)
            .background(background)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = chipInteractionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = chipInteractionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        onClick = onClick
                    )
                }
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = TypeScale.caption,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** Компактная плашка выбранного документа с крестиком. */
@Composable
private fun SelectedFileChip(
    file: SelectedFile,
    onRemove: () -> Unit
) {
    val extension = file.name.substringAfterLast('.', "").lowercase()
    Row(
        modifier = Modifier
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
            .padding(start = 7.dp, end = 3.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AttachmentBadge(name = file.name, size = 32.dp)
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = file.name,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp)
            )
            Text(
                text = attachmentTypeName(extension) + " · " +
                        DocumentExtractor.formatSize(file.sizeBytes),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.micro,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.width(3.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .semantics(mergeDescendants = true) { role = Role.Button }
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = RunnerIcons.Close,
                contentDescription = tr("Убрать файл", "Remove file"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

private sealed interface SelectedImageLoadState {
    data object Loading : SelectedImageLoadState
    data class Ready(val bitmap: ImageBitmap) : SelectedImageLoadState
    data object Failed : SelectedImageLoadState
}

/**
 * Превью прикреплённого изображения с кнопкой удаления.
 */
@Composable
private fun SelectedImageThumbnail(
    uri: Uri,
    onPreview: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val imageState = produceState<SelectedImageLoadState>(
        initialValue = SelectedImageLoadState.Loading,
        key1 = uri
    ) {
        value = withContext(Dispatchers.IO) {
            val bitmap = ImageUtils.decodeOrientedBitmap(context, uri.toString(), maxDimension = 256)
            if (bitmap != null) {
                SelectedImageLoadState.Ready(bitmap.asImageBitmap())
            } else {
                SelectedImageLoadState.Failed
            }
        }
    }

    Box(
        modifier = Modifier
            .size(58.dp)
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onPreview)
    ) {
        when (val state = imageState.value) {
            is SelectedImageLoadState.Ready -> {
                Image(
                    bitmap = state.bitmap,
                    contentDescription = tr("Прикрепленное фото", "Attached photo"),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            SelectedImageLoadState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            SelectedImageLoadState.Failed -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = RunnerIcons.BrokenImage,
                        contentDescription = tr("Изображение недоступно", "Image unavailable"),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(3.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.65f))
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick(label = tr("Удалить изображение", "Remove image")) {
                        onRemove()
                        true
                    }
                }
                .bounceClick(scaleDown = 0.85f) { onRemove() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = RunnerIcons.Close,
                contentDescription = tr("Удалить", "Remove"),
                tint = Color.White,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

/**
 * Многофункциональная кнопка действия:
 * - Выполняется задача: красный StopSquare.
 * - Есть текст или фото: акцентный синий ArrowUp (Отправить).
 * - Поле пустое и не выполняется: микрофон (Голосовой ввод), пульсирующий во время записи.
 */
internal enum class ActionButtonMode {
    STOP,
    RECORDING,
    SEND,
    MIC
}

internal fun canSendMessage(hasContent: Boolean, isRunning: Boolean, isListening: Boolean): Boolean =
    hasContent && !isRunning && !isListening

internal fun canQueueMessage(
    hasContent: Boolean,
    isRunning: Boolean,
    isListening: Boolean,
    allowQueue: Boolean
): Boolean = allowQueue && hasContent && isRunning && !isListening

/**
 * Определяет, можно ли выполнить действие по нажатию Enter / IME Send.
 * Во время работы агента разрешаем slash-команды с [SlashCommand.availableWhileRunning]
 * (например, `/stop` и `/help`), не разблокируя отправку обычных сообщений.
 */
internal fun canSubmitOnEnter(
    rawText: String,
    hasContent: Boolean,
    isRunning: Boolean,
    isListening: Boolean,
    hasCommandHandler: Boolean,
    commands: List<SlashCommand> = SlashCommands.all
): Boolean {
    if (canSendMessage(hasContent = hasContent, isRunning = isRunning, isListening = isListening)) {
        return true
    }
    if (!isRunning || isListening || !hasCommandHandler) return false
    val trimmed = rawText.trim()
    if (!trimmed.startsWith("/")) return false
    val parsed = SlashCommandParser.parse(trimmed, commands)
    if (parsed != null) return parsed.command.availableWhileRunning
    if (trimmed.none { it.isWhitespace() }) {
        val matches = SlashCommandParser.paletteMatches(trimmed, commands)
        return matches.size == 1 && matches.first().availableWhileRunning
    }
    return false
}

internal fun resolveActionButtonMode(
    isRunning: Boolean,
    isListening: Boolean,
    canSend: Boolean
): ActionButtonMode = when {
    isRunning -> ActionButtonMode.STOP
    isListening -> ActionButtonMode.RECORDING
    canSend -> ActionButtonMode.SEND
    else -> ActionButtonMode.MIC
}

internal enum class VoiceGestureOutcome {
    NONE,
    CANCEL,
    LOCK
}

internal fun evaluateVoiceSwipe(
    dragX: Float,
    dragY: Float,
    cancelThresholdPx: Float,
    lockThresholdPx: Float
): VoiceGestureOutcome = when {
    dragX <= -cancelThresholdPx && abs(dragX) >= abs(dragY) -> VoiceGestureOutcome.CANCEL
    dragY <= -lockThresholdPx && abs(dragY) > abs(dragX) -> VoiceGestureOutcome.LOCK
    else -> VoiceGestureOutcome.NONE
}

internal fun shouldLockOnQuickRelease(holdDurationMs: Long): Boolean = holdDurationMs < 320L

internal fun formatVoiceDuration(elapsedSec: Int): String {
    val safe = elapsedSec.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "$mins:${secs.toString().padStart(2, '0')}"
}

@Composable
private fun VoiceRecordingBar(
    elapsedSec: Int,
    rmsLevel: Float,
    isLocked: Boolean,
    cancelProgress: Float,
    lockProgress: Float,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pulseAlpha = if (MotionSettings.enabled) {
        val transition = rememberInfiniteTransition(label = "voice_rec_pulse")
        val anim by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650),
                repeatMode = RepeatMode.Reverse
            ),
            label = "voice_dot_alpha"
        )
        anim
    } else {
        1f
    }

    val errorColor = MaterialTheme.colorScheme.error
    val primaryColor = MaterialTheme.colorScheme.primary
    val borderColor = lerp(
        primaryColor.copy(alpha = 0.45f),
        errorColor.copy(alpha = 0.8f),
        cancelProgress
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.8.dp, borderColor),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer { alpha = pulseAlpha }
                    .clip(CircleShape)
                    .background(errorColor)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = formatVoiceDuration(elapsedSec),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.caption,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.width(10.dp))

            VoiceWaveformBars(
                rmsLevel = rmsLevel,
                barColor = lerp(primaryColor, errorColor, cancelProgress),
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            if (isLocked) {
                Box(
                    modifier = Modifier
                        .clip(RunnerShapes.pill)
                        .clickable(onClick = onCancel)
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Отмена", "Cancel"),
                        color = errorColor,
                        fontSize = TypeScale.caption,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Row(
                    modifier = Modifier
                        .clip(RunnerShapes.pill)
                        .background(primaryColor.copy(alpha = 0.16f))
                        .border(0.6.dp, primaryColor.copy(alpha = 0.5f), RunnerShapes.pill)
                        .clickable(onClick = onDone)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RunnerIcons.Check,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = tr("Готово", "Done"),
                        color = primaryColor,
                        fontSize = TypeScale.caption,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("‹ Отмена", "‹ Cancel"),
                        color = lerp(
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            errorColor,
                            cancelProgress
                        ),
                        fontSize = TypeScale.micro,
                        fontWeight = if (cancelProgress > 0.35f) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier.graphicsLayer {
                            translationX = -cancelProgress * 10f
                        }
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.graphicsLayer {
                            translationY = -lockProgress * 6f
                        }
                    ) {
                        Icon(
                            imageVector = RunnerIcons.PushPin,
                            contentDescription = null,
                            tint = lerp(
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                primaryColor,
                                lockProgress
                            ),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = "↑",
                            color = lerp(
                                MaterialTheme.colorScheme.onSurfaceVariant,
                                primaryColor,
                                lockProgress
                            ),
                            fontSize = TypeScale.micro,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceWaveformBars(
    rmsLevel: Float,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val phase = if (MotionSettings.enabled) {
        val transition = rememberInfiniteTransition(label = "voice_wave")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 6.2831855f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Restart
            ),
            label = "voice_wave_phase"
        )
        anim
    } else {
        0f
    }
    val normalizedRms = (rmsLevel / 10f).coerceIn(0f, 1f)
    val barWeights = remember { floatArrayOf(0.45f, 0.72f, 0.92f, 1.0f, 0.85f, 0.96f, 0.78f, 0.62f, 0.42f) }

    Row(
        modifier = modifier.height(20.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        barWeights.forEachIndexed { index, weight ->
            val wave = ((sin(phase + index * 0.75f) + 1f) * 0.5f)
            val targetFraction = (0.18f + (0.22f + normalizedRms * 0.6f) * weight * (0.45f + 0.55f * wave))
                .coerceIn(0.18f, 1f)
            val animatedFraction by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = tween(durationMillis = 90),
                label = "wave_bar_$index"
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(20.dp * animatedFraction)
                    .clip(CircleShape)
                    .background(barColor.copy(alpha = 0.55f + 0.45f * animatedFraction))
            )
        }
    }
}

@Composable
private fun SendMicStopButton(
    isRunning: Boolean,
    canSend: Boolean,
    isListening: Boolean,
    rmsLevel: Float,
    voiceLocked: Boolean,
    voiceDragX: Float,
    voiceDragY: Float,
    cancelThresholdPx: Float,
    lockThresholdPx: Float,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onMicClick: () -> Unit,
    onVoiceHoldStart: () -> Boolean,
    onVoiceDrag: (Float, Float) -> Unit,
    onVoiceLock: () -> Unit,
    onVoiceCancel: () -> Unit,
    onVoiceFinish: () -> Unit
) {
    val mode = resolveActionButtonMode(isRunning = isRunning, isListening = isListening, canSend = canSend)
    val isVoiceMode = mode == ActionButtonMode.MIC || mode == ActionButtonMode.RECORDING

    val latestIsListening by rememberUpdatedState(isListening)
    val latestOnHoldStart by rememberUpdatedState(onVoiceHoldStart)
    val latestOnVoiceDrag by rememberUpdatedState(onVoiceDrag)
    val latestOnVoiceLock by rememberUpdatedState(onVoiceLock)
    val latestOnVoiceCancel by rememberUpdatedState(onVoiceCancel)
    val latestOnVoiceFinish by rememberUpdatedState(onVoiceFinish)

    val background by animateColorAsState(
        targetValue = when (mode) {
            ActionButtonMode.STOP -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
            ActionButtonMode.RECORDING -> MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
            ActionButtonMode.SEND -> MaterialTheme.colorScheme.primary
            ActionButtonMode.MIC -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "send_background"
    )

    val iconTint by animateColorAsState(
        targetValue = when (mode) {
            ActionButtonMode.STOP, ActionButtonMode.RECORDING -> MaterialTheme.colorScheme.error
            ActionButtonMode.SEND -> MaterialTheme.colorScheme.onPrimary
            ActionButtonMode.MIC -> MaterialTheme.colorScheme.primary
        },
        animationSpec = MotionTokens.effectsFast(),
        label = "send_tint"
    )

    val baseScale = when (mode) {
        ActionButtonMode.RECORDING -> 1.06f + (rmsLevel / 10f).coerceIn(0f, 1f) * 0.16f
        ActionButtonMode.SEND, ActionButtonMode.STOP -> 1f
        ActionButtonMode.MIC -> 0.94f
    }

    val buttonScale by animateFloatAsState(
        targetValue = baseScale,
        animationSpec = MotionTokens.spatialFast(),
        label = "send_scale"
    )

    val actionLabel = when (mode) {
        ActionButtonMode.STOP -> tr("Остановить", "Stop")
        ActionButtonMode.RECORDING -> tr("Остановить запись", "Stop recording")
        ActionButtonMode.SEND -> tr("Отправить", "Send")
        ActionButtonMode.MIC -> tr("Удерживайте для записи голоса", "Hold to record voice")
    }
    fun activate() {
        when (mode) {
            ActionButtonMode.STOP -> onStop()
            ActionButtonMode.RECORDING, ActionButtonMode.MIC -> onMicClick()
            ActionButtonMode.SEND -> onSend()
        }
    }

    val interactionModifier = if (isVoiceMode) {
        Modifier.pointerInput(isVoiceMode, cancelThresholdPx, lockThresholdPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()

                if (latestIsListening) {
                    var released = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            released = true
                            break
                        }
                    }
                    if (released) {
                        latestOnVoiceFinish()
                    }
                    return@awaitEachGesture
                }

                if (!latestOnHoldStart()) {
                    return@awaitEachGesture
                }

                val startTime = System.currentTimeMillis()
                var totalDx = 0f
                var totalDy = 0f
                var outcome = VoiceGestureOutcome.NONE
                var releasedNormally = false

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        releasedNormally = true
                        break
                    }
                    val delta = change.positionChange()
                    if (delta != Offset.Zero) {
                        change.consume()
                        totalDx += delta.x
                        totalDy += delta.y
                        latestOnVoiceDrag(totalDx, totalDy)
                        outcome = evaluateVoiceSwipe(
                            dragX = totalDx,
                            dragY = totalDy,
                            cancelThresholdPx = cancelThresholdPx,
                            lockThresholdPx = lockThresholdPx
                        )
                        if (outcome != VoiceGestureOutcome.NONE) {
                            break
                        }
                    }
                }

                when (outcome) {
                    VoiceGestureOutcome.CANCEL -> latestOnVoiceCancel()
                    VoiceGestureOutcome.LOCK -> latestOnVoiceLock()
                    VoiceGestureOutcome.NONE -> {
                        if (!releasedNormally) {
                            latestOnVoiceCancel()
                        } else if (shouldLockOnQuickRelease(System.currentTimeMillis() - startTime)) {
                            latestOnVoiceLock()
                        } else {
                            latestOnVoiceFinish()
                        }
                    }
                }
            }
        }
    } else {
        Modifier.bounceClick(enabled = true, scaleDown = 0.90f) {
            activate()
        }
    }

    Box(
        modifier = Modifier
            .size(accessibleTouchSize(38.dp))
            .graphicsLayer {
                scaleX = buttonScale
                scaleY = buttonScale
                if (isListening && !voiceLocked) {
                    translationX = voiceDragX.coerceIn(-36f, 0f)
                    translationY = voiceDragY.coerceIn(-28f, 0f)
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = actionLabel) {
                    activate()
                    true
                }
            }
            .clip(CircleShape)
            .background(background)
            .then(interactionModifier),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = mode to voiceLocked,
            transitionSpec = { MotionTokens.iconSwapTransition() },
            label = "send_action_icon"
        ) { (targetMode, locked) ->
            val icon = when (targetMode) {
                ActionButtonMode.STOP -> RunnerIcons.StopFilled
                ActionButtonMode.RECORDING -> if (locked) RunnerIcons.StopFilled else RunnerIcons.Mic
                ActionButtonMode.MIC -> RunnerIcons.Mic
                ActionButtonMode.SEND -> RunnerIcons.ArrowUpward
            }
            Icon(
                imageVector = icon,
                contentDescription = actionLabel,
                tint = iconTint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun QueueSendButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(accessibleTouchSize(38.dp))
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = tr("Поставить в очередь", "Queue message")) {
                    onClick()
                    true
                }
            }
            .bounceClick(scaleDown = 0.90f) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = RunnerIcons.ArrowUpward,
            contentDescription = tr("Поставить в очередь", "Queue message"),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

/** Чип фрагмента буфера обмена, добавленного через `@clipboard` / `@буфер`. */
@Composable
private fun SelectedClipboardChip(
    snippet: ClipboardSnippet,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RunnerShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
            .padding(start = 8.dp, end = 3.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RunnerShapes.small)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = RunnerIcons.ContentPaste,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = tr("Буфер обмена · ${snippet.charCount} симв.", "Clipboard · ${snippet.charCount} chars"),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = TypeScale.label,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = snippet.preview,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = TypeScale.micro,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 170.dp)
            )
        }
        Spacer(modifier = Modifier.width(3.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .semantics(mergeDescendants = true) { role = Role.Button }
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = RunnerIcons.Close,
                contentDescription = tr("Убрать фрагмент буфера", "Remove clipboard snippet"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/** Палитра быстрого выбора `@clipboard` и файлов/папок рабочей директории. */
@Composable
private fun MentionPalette(
    showClipboard: Boolean,
    entries: List<WorkspaceMentionEntry>,
    workingDir: String,
    onPickClipboard: () -> Unit,
    onPickEntry: (WorkspaceMentionEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnglish = AppLocale.isEnglish
    val folderLabel = remember(workingDir, isEnglish) {
        workingDir.trim().trimEnd('/').substringAfterLast('/').ifBlank { tr("Память", "Storage") }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RunnerShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = 4.dp
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .padding(vertical = 4.dp)
        ) {
            if (showClipboard) {
                item(key = "mention_clipboard") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onPickClipboard)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = RunnerIcons.ContentPaste,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("@clipboard · Буфер обмена", "@clipboard · Clipboard"),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.label,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            Text(
                                text = tr(
                                    "Вставить содержимое буфера аккуратным чипом-вложением",
                                    "Attach clipboard text as a compact chip"
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = TypeScale.micro,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (entries.isNotEmpty()) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                            thickness = 0.5.dp
                        )
                    }
                }
            }

            if (entries.isNotEmpty()) {
                item(key = "mention_header") {
                    Text(
                        text = tr("Файлы · $folderLabel", "Files · $folderLabel"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = TypeScale.micro,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                items(entries, key = { it.path }) { entry ->
                    val isImg = !entry.isDirectory && com.runner.app.util.ImageUtils.isImageFile(entry.name)
                    val icon = when {
                        entry.isDirectory -> RunnerIcons.Folder
                        isImg -> RunnerIcons.Image
                        else -> RunnerIcons.Article
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickEntry(entry) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = TypeScale.label,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (entry.relativePath != entry.name) {
                                Text(
                                    text = entry.relativePath,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = TypeScale.micro,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (!entry.isDirectory && entry.sizeBytes > 0L) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = DocumentExtractor.formatSize(entry.sizeBytes),
                                color = MaterialTheme.colorScheme.outline,
                                fontSize = TypeScale.micro
                            )
                        }
                    }
                }
            }
        }
    }
}
