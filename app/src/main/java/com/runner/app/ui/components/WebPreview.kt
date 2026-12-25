package com.runner.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.runner.app.data.WebAppRuntimePolicy
import com.runner.app.data.WebAppThemePalette
import com.runner.app.ui.theme.RunnerShapes
import com.runner.app.ui.theme.TypeScale
import com.runner.app.util.tr
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Источник превью: либо разметка прямо из сообщения, либо файл на диске,
 * который агент только что создал тулом write_file.
 */
data class WebPreviewSource(
    val title: String,
    val html: String? = null,
    val filePath: String? = null,
    val rawCode: String? = null,
    val isSvg: Boolean = false
)

private val FENCED_BLOCK = Regex("```([A-Za-z0-9+#.-]*)[ \\t]*\\r?\\n([\\s\\S]*?)```")

private val WEB_EXTENSIONS = listOf(".html", ".htm", ".svg")

internal fun isSvgMarkup(body: String): Boolean =
    body.trimStart().startsWith("<svg", ignoreCase = true)

internal fun isHtmlMarkup(body: String): Boolean {
    val head = body.trimStart()
    return head.startsWith("<!doctype", ignoreCase = true) ||
            head.startsWith("<html", ignoreCase = true)
}

/**
 * Проверяет, является ли fenced-блок кода в Markdown готовым HTML или SVG мини-приложением.
 */
fun isWebMiniAppBlock(language: String, code: String): Boolean {
    val cleanLang = language.trim().lowercase()
    val body = code.trim()
    if (body.isEmpty()) return false
    return cleanLang == "html" ||
            cleanLang == "htm" ||
            cleanLang == "svg" ||
            isSvgMarkup(body) ||
            isHtmlMarkup(body)
}

/**
 * Ищет в ответе модели блок с HTML или SVG. Отдельно ловит случай, когда модель
 * выдала разметку вообще без ограждения — тогда смотрим на начало текста.
 */
fun findWebPreviewInMarkdown(text: String): WebPreviewSource? {
    for (match in FENCED_BLOCK.findAll(text)) {
        val language = match.groupValues[1].lowercase()
        val body = match.groupValues[2].trim()
        if (body.isEmpty()) continue

        val svg = language == "svg" || isSvgMarkup(body)
        val html = language == "html" || language == "htm" || isHtmlMarkup(body)
        if (svg || html) {
            return WebPreviewSource(
                title = WebAppRuntimePolicy.extractTitle(body, svg),
                html = buildPreviewHtml(body, svg),
                rawCode = body,
                isSvg = svg
            )
        }
    }

    val trimmed = text.trimStart()
    if (trimmed.length > 120 && (isHtmlMarkup(trimmed) || isSvgMarkup(trimmed))) {
        val svg = isSvgMarkup(trimmed)
        return WebPreviewSource(
            title = WebAppRuntimePolicy.extractTitle(trimmed, svg),
            html = buildPreviewHtml(trimmed, svg),
            rawCode = trimmed,
            isSvg = svg
        )
    }
    return null
}

/**
 * Стабильный ключ inline-WebView для пула «максимум 1 активный WebView в чате».
 */
fun computeInlineWebViewKey(language: String, code: String): String {
    val trimmed = code.trim()
    val isSvg = language.trim().equals("svg", ignoreCase = true) || isSvgMarkup(trimmed)
    return "inline_web_${isSvg}_${trimmed.hashCode()}_${trimmed.length}"
}

/**
 * Находит ключ первого fenced HTML/SVG мини-приложения в сообщении
 * для автоактивации самого свежего виджета в чате.
 */
fun findFirstFencedWebMiniAppKey(text: String): String? {
    for (match in FENCED_BLOCK.findAll(text)) {
        val lang = match.groupValues[1]
        val code = match.groupValues[2]
        if (isWebMiniAppBlock(lang, code)) {
            return computeInlineWebViewKey(lang, code)
        }
    }
    return null
}

/**
 * Проверяет, содержит ли сообщение хотя бы один fenced HTML/SVG-блок, который
 * уже рендерится встроенной карточкой прямо в `MarkdownView` (чтобы не дублировать
 * кнопку «Открыть превью» под тем же сообщением).
 */
fun hasFencedWebMiniApp(text: String): Boolean =
    findFirstFencedWebMiniAppKey(text) != null

/** Превью для файла, который агент записал через write_file. */
fun findWebPreviewInToolCall(
    toolName: String,
    args: String?,
    output: String?
): WebPreviewSource? {
    if (toolName != "write_file") return null

    val declared = try {
        if (args.isNullOrBlank()) null else JSONObject(args).optString("path").takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        null
    } ?: return null

    if (WEB_EXTENSIONS.none { declared.endsWith(it, ignoreCase = true) }) return null

    // Абсолютный путь надёжнее брать из resolved_path: в аргументах он может быть относительным
    val resolved = output
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("resolved_path") }
        ?.substringAfter(':', "")
        ?.trim()
        ?.takeIf { it.isNotBlank() }

    val absolute = resolved ?: declared
    if (!absolute.startsWith("/")) return null

    return WebPreviewSource(
        title = absolute.substringAfterLast('/'),
        filePath = absolute,
        isSvg = absolute.endsWith(".svg", ignoreCase = true)
    )
}

/** Собирает палитру текущей Material 3 темы Runner для проброса в WebView. */
@Composable
fun rememberWebAppThemePalette(): WebAppThemePalette {
    val scheme = MaterialTheme.colorScheme
    return remember(
        scheme.background,
        scheme.surfaceContainerLow,
        scheme.surfaceContainerHigh,
        scheme.onSurface,
        scheme.onSurfaceVariant,
        scheme.primary,
        scheme.onPrimary,
        scheme.outlineVariant
    ) {
        WebAppThemePalette(
            bg = scheme.background.toHexRgb(),
            surface = scheme.surfaceContainerLow.toHexRgb(),
            surfaceAlt = scheme.surfaceContainerHigh.toHexRgb(),
            text = scheme.onSurface.toHexRgb(),
            muted = scheme.onSurfaceVariant.toHexRgb(),
            accent = scheme.primary.toHexRgb(),
            onAccent = scheme.onPrimary.toHexRgb(),
            border = scheme.outlineVariant.toHexRgb(),
            isDark = scheme.background.luminance() < 0.5f
        )
    }
}

private fun Color.toHexRgb(): String =
    String.format("#%06X", 0xFFFFFF and toArgb())

private fun buildPreviewHtml(
    body: String,
    svg: Boolean,
    palette: WebAppThemePalette = WebAppThemePalette()
): String = WebAppRuntimePolicy.buildThemedHtml(
    body = body,
    isSvg = svg,
    palette = palette,
    includeBridgeShim = true
)

/**
 * Безопасный JS-мост `window.__RunnerNativeBridge` (обёрнут в `window.RunnerBridge`).
 * Все вызовы санитизируются и уходят на main thread; `sendMessage` защищён
 * rate-limit'ом, чтобы сломанный скрипт в HTML не мог заспамить чат.
 */
private class RunnerNativeWebBridge(
    private val context: Context,
    private val isBusy: () -> Boolean,
    private val onSendMessage: (String) -> Unit,
    private val onExpand: () -> Unit,
    private val onHeightChange: (Int) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var lastSentAtMs = 0L

    @JavascriptInterface
    fun sendMessage(raw: String?) {
        val clean = WebAppRuntimePolicy.sanitizeBridgeText(
            raw,
            WebAppRuntimePolicy.MAX_BRIDGE_SEND_CHARS
        )
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastSentAtMs < 1_500L) return
        lastSentAtMs = now
        mainHandler.post {
            if (isBusy()) {
                Toast.makeText(
                    context,
                    tr("Дождитесь завершения текущего ответа", "Wait for the current response to finish"),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                onSendMessage(clean)
            }
        }
    }

    @JavascriptInterface
    fun copy(raw: String?) {
        val clean = WebAppRuntimePolicy.sanitizeBridgeText(
            raw,
            WebAppRuntimePolicy.MAX_BRIDGE_COPY_CHARS
        )
        if (clean.isEmpty()) return
        mainHandler.post {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Runner", clean))
            Toast.makeText(context, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun toast(raw: String?) {
        val clean = WebAppRuntimePolicy.sanitizeBridgeText(
            raw,
            WebAppRuntimePolicy.MAX_BRIDGE_TOAST_CHARS
        )
        if (clean.isEmpty()) return
        mainHandler.post {
            Toast.makeText(context, clean, Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun expand() {
        mainHandler.post { onExpand() }
    }

    @JavascriptInterface
    fun setHeight(px: Int) {
        val clamped = WebAppRuntimePolicy.clampInlineHeightDp(px)
        mainHandler.post { onHeightChange(clamped) }
    }
}

/**
 * Встроенная карточка HTML/SVG мини-приложения прямо внутри сообщения чата.
 *
 * Особенности:
 * - сворачивает простыню исходного HTML за кнопку «Код», оставляя в чате сам виджет;
 * - пробрасывает CSS-переменные текущей темы Runner и `window.RunnerBridge`;
 * - держит одновременно активным максимум один inline-WebView в ленте (через
 *   [InlineUiHost.activeWebViewKey]), защищая слабые Android-устройства от OOM.
 */
@Composable
fun InlineWebAppCard(
    code: String,
    language: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val host = LocalInlineUiHost.current
    val palette = rememberWebAppThemePalette()
    val surfaceArgb = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()

    val trimmedCode = remember(code) { code.trim() }
    val isSvg = remember(language, trimmedCode) {
        language.trim().equals("svg", ignoreCase = true) || isSvgMarkup(trimmedCode)
    }
    val title = remember(trimmedCode, isSvg) {
        WebAppRuntimePolicy.extractTitle(trimmedCode, isSvg)
    }
    val webViewKey = remember(language, trimmedCode) {
        computeInlineWebViewKey(language, trimmedCode)
    }
    val lineCount = remember(trimmedCode) {
        trimmedCode.count { it == '\n' } + 1
    }

    var showCode by remember(webViewKey) { mutableStateOf(false) }
    var heightDp by remember(webViewKey) {
        mutableIntStateOf(
            if (isSvg) 220 else WebAppRuntimePolicy.DEFAULT_INLINE_HEIGHT_DP
        )
    }
    var reloadToken by remember(webViewKey) { mutableIntStateOf(0) }
    var loading by remember(webViewKey) { mutableStateOf(true) }

    val isActive = host.enabled && host.activeWebViewKey == webViewKey && !showCode
    val themedHtml = remember(trimmedCode, isSvg, palette) {
        buildPreviewHtml(trimmedCode, isSvg, palette)
    }
    val openFullscreen: () -> Unit = {
        host.onOpenPreview(
            WebPreviewSource(
                title = title,
                html = themedHtml,
                rawCode = trimmedCode,
                isSvg = isSvg
            )
        )
    }

    DisableSelection {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RunnerShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                0.8.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Компактная шапка карточки мини-приложения
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RunnerIcons.PlayCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.label,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isSvg) {
                                tr("SVG-графика · $lineCount стр.", "SVG graphic · $lineCount lines")
                            } else {
                                tr("Мини-приложение · $lineCount стр.", "Mini-app · $lineCount lines")
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                    if (isActive) {
                        IconButton(
                            onClick = { reloadToken++ },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Refresh,
                                contentDescription = tr("Перезагрузить", "Reload"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { showCode = !showCode },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Code,
                            contentDescription = if (showCode) {
                                tr("Показать мини-приложение", "Show mini-app")
                            } else {
                                tr("Показать код", "Show code")
                            },
                            tint = if (showCode) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = openFullscreen,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.OpenInNew,
                            contentDescription = tr("На весь экран", "Fullscreen"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    thickness = 0.5.dp
                )

                if (showCode) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = trimmedCode,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 36,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("HTML", trimmedCode))
                                    Toast.makeText(context, tr("Код скопирован", "Code copied"), Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text(tr("Копировать код", "Copy code"), fontSize = TypeScale.micro)
                            }
                        }
                    }
                } else if (isActive) {
                    val latestBusy by rememberUpdatedState(host.isRunning)
                    val latestSend by rememberUpdatedState(host.onSendMessage)
                    val latestExpand by rememberUpdatedState(openFullscreen)
                    var webView by remember(webViewKey) { mutableStateOf<WebView?>(null) }

                    DisposableEffect(webViewKey) {
                        onDispose {
                            webView?.removeJavascriptInterface("__RunnerNativeBridge")
                            webView?.stopLoading()
                            webView?.loadUrl("about:blank")
                            webView?.destroy()
                            webView = null
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heightDp.dp)
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val bridge = RunnerNativeWebBridge(
                                    context = ctx,
                                    isBusy = { latestBusy },
                                    onSendMessage = { latestSend(it) },
                                    onExpand = { latestExpand() },
                                    onHeightChange = { h -> heightDp = h }
                                )
                                createSandboxedWebView(
                                    context = ctx,
                                    backgroundArgb = surfaceArgb,
                                    allowLocalFile = false,
                                    allowedDirCanonicalPath = null,
                                    bridge = bridge,
                                    onPageLoaded = { loading = false }
                                ).apply {
                                    loadDataWithBaseURL(null, themedHtml, "text/html", "UTF-8", null)
                                    tag = reloadToken to themedHtml.hashCode()
                                    webView = this
                                }
                            },
                            update = { view ->
                                val expectedTag = reloadToken to themedHtml.hashCode()
                                if (view.tag != expectedTag) {
                                    view.tag = expectedTag
                                    loading = true
                                    view.setBackgroundColor(surfaceArgb)
                                    view.loadDataWithBaseURL(null, themedHtml, "text/html", "UTF-8", null)
                                }
                            }
                        )

                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(24.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else {
                    // Лёгкая заглушка без WebView (0 МБ памяти, пока юзер не запустит)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (host.enabled) {
                            Button(
                                onClick = {
                                    loading = true
                                    host.onActivateWebView(webViewKey)
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = RunnerIcons.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(tr("Запустить", "Run inline"), fontSize = TypeScale.caption)
                            }
                        }
                        OutlinedButton(
                            onClick = openFullscreen,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(tr("На весь экран", "Fullscreen"), fontSize = TypeScale.caption)
                        }
                    }
                }
            }
        }
    }
}

/** Компактная кнопка «Открыть превью» под сообщением или шагом write_file. */
@Composable
fun PreviewButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RunnerShapes.small
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
            .border(
                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = RunnerIcons.PlayCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = MaterialTheme.colorScheme.primary,
            fontSize = TypeScale.label,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Полноэкранное окно с живым превью. WebView создаётся один раз и уничтожается
 * при закрытии: иначе он держит ссылку на активити и течёт.
 */
@Composable
fun WebPreviewDialog(
    source: WebPreviewSource,
    onDismiss: () -> Unit,
    onSendMessage: (String) -> Unit = {},
    isRunning: Boolean = false
) {
    val palette = rememberWebAppThemePalette()
    val surfaceArgb = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var showCode by remember { mutableStateOf(false) }

    val latestBusy by rememberUpdatedState(isRunning)
    val latestSend by rememberUpdatedState(onSendMessage)
    val latestDismiss by rememberUpdatedState(onDismiss)

    val effectiveSource = remember(source, palette) {
        if (source.filePath != null) {
            source
        } else {
            val baseMarkup = source.rawCode ?: source.html.orEmpty()
            source.copy(html = buildPreviewHtml(baseMarkup, source.isSvg, palette))
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.removeJavascriptInterface("__RunnerNativeBridge")
            webView?.stopLoading()
            webView?.loadUrl("about:blank")
            webView?.destroy()
            webView = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            shape = RunnerShapes.large,
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.88f)
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RunnerIcons.PlayCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = source.title,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = TypeScale.body,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (source.filePath != null) {
                                tr("файл на устройстве", "local file")
                            } else {
                                tr("мини-приложение", "mini-app")
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = TypeScale.caption
                        )
                    }
                    if (!source.rawCode.isNullOrBlank()) {
                        IconButton(
                            onClick = { showCode = !showCode },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Code,
                                contentDescription = tr("Код", "Code"),
                                tint = if (showCode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    if (!showCode) {
                        IconButton(
                            onClick = { reloadToken++ },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = RunnerIcons.Refresh,
                                contentDescription = tr("Перезагрузить", "Reload"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = RunnerIcons.Close,
                            contentDescription = tr("Закрыть", "Close"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    thickness = 0.5.dp
                )

                if (showCode && !source.rawCode.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("HTML", source.rawCode))
                                    Toast.makeText(context, tr("Код скопирован", "Code copied"), Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text(tr("Копировать код", "Copy code"))
                            }
                        }
                        Text(
                            text = source.rawCode,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    Box(modifier = Modifier.weight(1f)) {
                        val allowedDirCanonicalPath = remember(source.filePath) {
                            source.filePath?.let { path ->
                                runCatching { File(path).canonicalFile.parentFile?.canonicalPath }.getOrNull()
                            }
                        }
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val bridge = RunnerNativeWebBridge(
                                    context = ctx,
                                    isBusy = { latestBusy },
                                    onSendMessage = { msg ->
                                        latestSend(msg)
                                        latestDismiss()
                                    },
                                    onExpand = {},
                                    onHeightChange = {}
                                )
                                createSandboxedWebView(
                                    context = ctx,
                                    backgroundArgb = surfaceArgb,
                                    allowLocalFile = source.filePath != null,
                                    allowedDirCanonicalPath = allowedDirCanonicalPath,
                                    bridge = bridge,
                                    onPageLoaded = { view ->
                                        loading = false
                                        // Для локальных file://-файлов докидываем RunnerBridge и CSS-переменные после загрузки
                                        if (source.filePath != null) {
                                            view?.injectRunnerThemeAndBridgeJs(palette)
                                        }
                                    }
                                ).apply {
                                    load(effectiveSource)
                                    tag = 0
                                    webView = this
                                }
                            },
                            update = { view ->
                                if (view.tag != reloadToken) {
                                    view.tag = reloadToken
                                    loading = true
                                    view.load(effectiveSource)
                                }
                            }
                        )

                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(28.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun createSandboxedWebView(
    context: Context,
    backgroundArgb: Int,
    allowLocalFile: Boolean,
    allowedDirCanonicalPath: String?,
    bridge: RunnerNativeWebBridge,
    onPageLoaded: (WebView?) -> Unit
): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
    settings.builtInZoomControls = true
    settings.displayZoomControls = false
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    // Доступ к файлам нужен только когда грузим файл с диска;
    // для разметки из сообщения он выключен, а межфайловый
    // доступ из file:// заблокирован всегда.
    settings.allowFileAccess = allowLocalFile
    settings.allowContentAccess = false
    @Suppress("DEPRECATION")
    settings.allowFileAccessFromFileURLs = false
    @Suppress("DEPRECATION")
    settings.allowUniversalAccessFromFileURLs = false
    setBackgroundColor(backgroundArgb)
    addJavascriptInterface(bridge, "__RunnerNativeBridge")
    webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView?, url: String?) {
            onPageLoaded(view)
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri = request?.url ?: return true
            val scheme = uri.scheme?.lowercase().orEmpty()
            if (scheme == "file" &&
                isAllowedWebPreviewFilePath(uri.path, allowedDirCanonicalPath)
            ) {
                return false
            }
            // Блокируем все внешние URL, intent://, javascript:, content://
            // и file:// за пределами папки просматриваемого файла.
            return true
        }

        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val uri = request?.url ?: return blockedWebPreviewResponse()
            val scheme = uri.scheme?.lowercase().orEmpty()
            return when (scheme) {
                "file" -> {
                    if (isAllowedWebPreviewFilePath(uri.path, allowedDirCanonicalPath)) {
                        null
                    } else {
                        blockedWebPreviewResponse()
                    }
                }
                "about", "data", "blob" -> null
                else -> blockedWebPreviewResponse()
            }
        }
    }
    webChromeClient = WebChromeClient()
}

private fun WebView.injectRunnerThemeAndBridgeJs(palette: WebAppThemePalette) {
    val js = """
        (function() {
          var r = document.documentElement;
          if (r && r.style) {
            r.style.setProperty('--runner-bg', '${palette.bg}');
            r.style.setProperty('--runner-surface', '${palette.surface}');
            r.style.setProperty('--runner-surface-alt', '${palette.surfaceAlt}');
            r.style.setProperty('--runner-text', '${palette.text}');
            r.style.setProperty('--runner-muted', '${palette.muted}');
            r.style.setProperty('--runner-accent', '${palette.accent}');
            r.style.setProperty('--runner-on-accent', '${palette.onAccent}');
            r.style.setProperty('--runner-border', '${palette.border}');
          }
          if (!window.RunnerBridge) {
            var theme = {"bg":"${palette.bg}","surface":"${palette.surface}","surfaceAlt":"${palette.surfaceAlt}","text":"${palette.text}","muted":"${palette.muted}","accent":"${palette.accent}","onAccent":"${palette.onAccent}","border":"${palette.border}","isDark":${palette.isDark}};
            function nc(m, a) {
              try {
                if (window.__RunnerNativeBridge && typeof window.__RunnerNativeBridge[m] === "function") {
                  return a === undefined ? window.__RunnerNativeBridge[m]() : window.__RunnerNativeBridge[m](a);
                }
              } catch (e) {}
            }
            window.RunnerBridge = Object.freeze({
              sendMessage: function(t) { nc("sendMessage", String(t == null ? "" : t)); },
              copy: function(t) { nc("copy", String(t == null ? "" : t)); },
              toast: function(t) { nc("toast", String(t == null ? "" : t)); },
              expand: function() { nc("expand"); },
              setHeight: function(px) { var n = Math.round(Number(px) || 0); if (n > 0) nc("setHeight", n); },
              getTheme: function() { return Object.assign({}, theme); }
            });
          }
        })();
    """.trimIndent()
    evaluateJavascript(js, null)
}

private fun blockedWebPreviewResponse(): WebResourceResponse =
    WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))

internal fun isAllowedWebPreviewFilePath(
    uriPath: String?,
    allowedDirCanonicalPath: String?
): Boolean {
    if (uriPath.isNullOrBlank() || allowedDirCanonicalPath.isNullOrBlank()) return false
    return try {
        val root = File(allowedDirCanonicalPath).canonicalPath.replace('\\', '/').trimEnd('/')
        if (root.isBlank() || root == "/") return false
        val target = File(uriPath).canonicalPath.replace('\\', '/').trimEnd('/')
        target == root || target.startsWith("$root/")
    } catch (_: Exception) {
        false
    }
}

private fun WebView.load(source: WebPreviewSource) {
    val path = source.filePath
    if (path != null) {
        loadUrl(Uri.fromFile(File(path)).toString())
    } else {
        // null как baseUrl: страница получает изолированный origin и не тянет
        // относительные ресурсы с диска
        loadDataWithBaseURL(null, source.html.orEmpty(), "text/html", "UTF-8", null)
    }
}
