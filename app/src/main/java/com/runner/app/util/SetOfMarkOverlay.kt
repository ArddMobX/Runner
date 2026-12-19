package com.runner.app.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import com.runner.app.service.RunnerAccessibilityService
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Платформонезависимый прямоугольник (удобен и для Canvas, и для JVM unit-тестов).
 */
data class SomRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Long get() = width.toLong() * height.toLong()

    fun intersects(other: SomRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

enum class SomCategory {
    CLICKABLE,
    EDITABLE,
    CHECKABLE,
    SCROLLABLE
}

data class SomCandidate(
    val elementId: Int,
    val bounds: SomRect,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isScrollable: Boolean,
    val isChecked: Boolean?,
    val hasLabel: Boolean
)

data class SomMark(
    val elementId: Int,
    val bounds: SomRect,
    val badgeRect: SomRect,
    val category: SomCategory,
    val colorArgb: Int
)

data class SomAnnotationResult(
    val dataUrl: String,
    val markedCount: Int,
    val width: Int,
    val height: Int
)

/**
 * Политика совместимости Set-of-Mark с текстовыми и мультимодальными моделями.
 */
object SomVisionPolicy {

    private val DEFINITELY_VISION_TOKENS = listOf(
        "gemini",
        "gpt-4o",
        "gpt-4.1",
        "gpt-4.5",
        "gpt-5",
        "gpt-4-vision",
        "gpt-4-turbo",
        "claude-3",
        "claude-4",
        "claude-sonnet",
        "claude-opus",
        "claude-haiku",
        "llama-4",
        "llama-3.2-11b-vision",
        "llama-3.2-90b-vision",
        "pixtral",
        "qwen2-vl",
        "qwen2.5-vl",
        "qwen-vl",
        "qvq",
        "vision",
        "-vl",
        "omni",
        "grok-2-vision",
        "grok-3",
        "grok-4",
        "glm-4v",
        "internvl",
        "minicpm-v",
        "kimi"
    )

    private val DEFINITELY_TEXT_ONLY_TOKENS = listOf(
        "deepseek-chat",
        "deepseek-reasoner",
        "deepseek-r1",
        "deepseek-v3",
        "deepseek-coder",
        "llama-3.1-",
        "llama-3.3-",
        "llama3-",
        "mixtral",
        "gemma-2",
        "gemma2",
        "qwen-2.5-coder",
        "qwen2.5-coder",
        "o1-mini",
        "o3-mini",
        "gpt-3.5",
        "codestral"
    )

    private val VISION_UNSUPPORTED_ERROR_MARKERS = listOf(
        "image_url",
        "does not support image",
        "doesn't support image",
        "not support image",
        "no endpoints found that support image",
        "multimodal",
        "vision is not supported",
        "images are not supported",
        "image input is not supported",
        "invalid_content_type",
        "expected string",
        "content must be a string"
    )

    /**
     * Определяет, поддерживает ли модель картинки.
     * Для неизвестных/кастомных моделей возвращает `true`, полагаясь на
     * автоматический откат [isVisionUnsupportedError] при HTTP 400.
     */
    fun likelySupportsVision(modelId: String): Boolean {
        val norm = modelId.trim().lowercase(Locale.ROOT)
        if (norm.isEmpty()) return false
        if (DEFINITELY_VISION_TOKENS.any { norm.contains(it) }) return true
        if (DEFINITELY_TEXT_ONLY_TOKENS.any { norm.contains(it) }) return false
        return true
    }

    /**
     * Распознаёт ошибку провайдера, вызванную тем, что модель не принимает `image_url`.
     */
    fun isVisionUnsupportedError(errorMessage: String): Boolean {
        val norm = errorMessage.lowercase(Locale.ROOT)
        if (norm.isBlank()) return false
        return VISION_UNSUPPORTED_ERROR_MARKERS.any { norm.contains(it) }
    }
}

/**
 * Генератор Set-of-Mark (SoM) разметки поверх скриншотов в Live-режиме.
 *
 * Рисует компактные цветные бирки `#1`, `#2`, `#3` с точными `element_id` из
 * [RunnerAccessibilityService.dumpScreenHierarchy], позволяя vision-модели
 * безошибочно кликать в WebView, картах и иконках без `contentDescription`.
 */
object SetOfMarkOverlay {

    internal const val MAX_SOM_MARKS = 45
    internal const val MAX_SOM_DIMENSION = 1080
    private const val JPEG_QUALITY = 78
    private const val MIN_ELEMENT_SIZE_PX = 12
    private const val MAX_BACKDROP_AREA_RATIO = 0.85

    const val SOM_MESSAGE_PREFIX = "[Set-of-Mark скриншот экрана]"
    private const val SOM_PRUNED_PLACEHOLDER = "[Предыдущий Set-of-Mark скриншот заменён свежим]"

    // Высококонтрастная палитра (хорошо читается и на светлых, и на тёмных экранах).
    private val BADGE_PALETTE = intArrayOf(
        0xFFE53935.toInt(), // Red
        0xFF1E88E5.toInt(), // Blue
        0xFF00897B.toInt(), // Teal
        0xFFFB8C00.toInt(), // Orange
        0xFF8E24AA.toInt(), // Purple
        0xFFD81B60.toInt(), // Pink
        0xFF3949AB.toInt(), // Indigo
        0xFF43A047.toInt()  // Green
    )

    /**
     * Рисует Set-of-Mark разметку поверх копии [source] и кодирует результат
     * в `data:image/jpeg;base64,...`. Исходный [source] не изменяется и не утилизируется здесь.
     */
    fun annotateAndEncode(
        source: Bitmap,
        nodes: List<RunnerAccessibilityService.NodeEntry>,
        screenWidth: Int,
        screenHeight: Int
    ): SomAnnotationResult? {
        if (source.width <= 0 || source.height <= 0 || nodes.isEmpty()) return null
        val refW = if (screenWidth > 0) screenWidth else source.width
        val refH = if (screenHeight > 0) screenHeight else source.height

        val candidates = nodes.map { node ->
            SomCandidate(
                elementId = node.id,
                bounds = SomRect(
                    left = node.bounds.left,
                    top = node.bounds.top,
                    right = node.bounds.right,
                    bottom = node.bounds.bottom
                ),
                isClickable = node.isClickable,
                isEditable = node.isEditable,
                isScrollable = node.isScrollable,
                isChecked = node.isChecked,
                hasLabel = node.text.isNotBlank() || node.description.isNotBlank()
            )
        }
        val selected = selectSomCandidates(candidates, refW, refH)
        if (selected.isEmpty()) return null

        val (targetW, targetH) = computeTargetSize(source.width, source.height, MAX_SOM_DIMENSION)
        val marks = computeSomMarks(
            candidates = selected,
            screenWidth = refW,
            screenHeight = refH,
            bitmapWidth = targetW,
            bitmapHeight = targetH
        )
        if (marks.isEmpty()) return null

        val annotated = if (targetW == source.width && targetH == source.height) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
            if (scaled.isMutable && scaled.config == Bitmap.Config.ARGB_8888) {
                scaled
            } else {
                scaled.copy(Bitmap.Config.ARGB_8888, true).also { scaled.recycle() }
            }
        } ?: return null

        return try {
            drawMarksOnBitmap(annotated, marks)
            val baos = ByteArrayOutputStream()
            annotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)
            val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            SomAnnotationResult(
                dataUrl = "data:image/jpeg;base64,$base64",
                markedCount = marks.size,
                width = targetW,
                height = targetH
            )
        } catch (_: Throwable) {
            null
        } finally {
            annotated.recycle()
        }
    }

    private fun drawMarksOnBitmap(bitmap: Bitmap, marks: List<SomMark>) {
        val canvas = Canvas(bitmap)
        val scale = (minOf(bitmap.width, bitmap.height) / 540f).coerceIn(0.85f, 1.8f)

        val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f * scale
        }
        val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(230, 255, 255, 255)
            strokeWidth = 1.4f * scale
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13.5f * scale
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val fontMetrics = textPaint.fontMetrics
        val cornerRadius = 4.5f * scale

        // Сначала рисуем тонкие рамки элементов, затем поверх — все бирки,
        // чтобы рамка другого элемента никогда не перечёркивала номер.
        for (mark in marks) {
            val rectF = RectF(
                mark.bounds.left.toFloat(),
                mark.bounds.top.toFloat(),
                mark.bounds.right.toFloat(),
                mark.bounds.bottom.toFloat()
            )
            boxFillPaint.color = (mark.colorArgb and 0x00FFFFFF) or 0x18000000
            canvas.drawRoundRect(rectF, cornerRadius, cornerRadius, boxFillPaint)
            boxStrokePaint.color = mark.colorArgb
            canvas.drawRoundRect(rectF, cornerRadius, cornerRadius, boxStrokePaint)
        }

        val badgeRadius = 5f * scale
        for (mark in marks) {
            val badgeF = RectF(
                mark.badgeRect.left.toFloat(),
                mark.badgeRect.top.toFloat(),
                mark.badgeRect.right.toFloat(),
                mark.badgeRect.bottom.toFloat()
            )
            badgeBgPaint.color = mark.colorArgb
            canvas.drawRoundRect(badgeF, badgeRadius, badgeRadius, badgeBgPaint)
            canvas.drawRoundRect(badgeF, badgeRadius, badgeRadius, badgeBorderPaint)

            val label = "#${mark.elementId}"
            val cx = badgeF.centerX()
            val cy = badgeF.centerY() - (fontMetrics.ascent + fontMetrics.descent) / 2f
            canvas.drawText(label, cx, cy, textPaint)
        }
    }

    /**
     * Отбирает интерактивные элементы для визуальной разметки:
     * отбрасывает микро-элементы и полноэкранные контейнеры-подложки,
     * отдавая приоритет кликабельным/редактируемым элементам и кнопкам без текста.
     */
    internal fun selectSomCandidates(
        candidates: List<SomCandidate>,
        screenWidth: Int,
        screenHeight: Int,
        maxMarks: Int = MAX_SOM_MARKS
    ): List<SomCandidate> {
        if (candidates.isEmpty() || screenWidth <= 0 || screenHeight <= 0 || maxMarks <= 0) {
            return emptyList()
        }
        val screenArea = screenWidth.toLong() * screenHeight.toLong()
        val maxArea = (screenArea * MAX_BACKDROP_AREA_RATIO).toLong()

        val interactive = candidates.filter { c ->
            val actionable = c.isClickable || c.isEditable || c.isChecked != null || c.isScrollable
            if (!actionable) return@filter false
            if (c.bounds.width < MIN_ELEMENT_SIZE_PX || c.bounds.height < MIN_ELEMENT_SIZE_PX) {
                return@filter false
            }
            if (c.bounds.right <= 0 || c.bounds.bottom <= 0 ||
                c.bounds.left >= screenWidth || c.bounds.top >= screenHeight
            ) {
                return@filter false
            }
            true
        }
        if (interactive.isEmpty()) return emptyList()

        // Отсекаем гигантские фоновые контейнеры, если помимо них есть более конкретные кнопки.
        val nonBackdrop = interactive.filter { c ->
            !(c.bounds.area >= maxArea && (c.isScrollable || !c.isEditable))
        }
        val pool = if (nonBackdrop.isNotEmpty()) nonBackdrop else interactive

        // Сначала поля ввода и кликабельные элементы (в т.ч. иконки без текста — для них SoM критичен),
        // скролл-контейнеры — в последнюю очередь. Внутри группы сохраняем естественный порядок #id.
        val prioritized = pool.sortedWith(
            compareBy<SomCandidate>(
                {
                    when {
                        it.isEditable -> 0
                        (it.isClickable || it.isChecked != null) && !it.hasLabel -> 1
                        it.isClickable || it.isChecked != null -> 2
                        else -> 3
                    }
                },
                { it.elementId }
            )
        )
        return prioritized.take(maxMarks).sortedBy { it.elementId }
    }

    /**
     * Масштабирует прямоугольники элементов и раскладывает бирки `#id` так,
     * чтобы они не выходили за края экрана и не перекрывали друг друга.
     */
    internal fun computeSomMarks(
        candidates: List<SomCandidate>,
        screenWidth: Int,
        screenHeight: Int,
        bitmapWidth: Int,
        bitmapHeight: Int
    ): List<SomMark> {
        if (candidates.isEmpty() || screenWidth <= 0 || screenHeight <= 0 ||
            bitmapWidth <= 0 || bitmapHeight <= 0
        ) {
            return emptyList()
        }
        val scaleX = bitmapWidth.toFloat() / screenWidth.toFloat()
        val scaleY = bitmapHeight.toFloat() / screenHeight.toFloat()
        val uiScale = (minOf(bitmapWidth, bitmapHeight) / 540f).coerceIn(0.85f, 1.8f)
        val badgeHeight = (22f * uiScale).roundToInt().coerceAtLeast(18)
        val charWidth = (8.5f * uiScale).roundToInt().coerceAtLeast(7)
        val horizPad = (10f * uiScale).roundToInt().coerceAtLeast(8)

        val placedBadges = mutableListOf<SomRect>()
        val result = mutableListOf<SomMark>()

        candidates.forEachIndexed { idx, candidate ->
            val left = (candidate.bounds.left * scaleX).roundToInt().coerceIn(0, bitmapWidth - 1)
            val top = (candidate.bounds.top * scaleY).roundToInt().coerceIn(0, bitmapHeight - 1)
            val right = (candidate.bounds.right * scaleX).roundToInt().coerceIn(left + 1, bitmapWidth)
            val bottom = (candidate.bounds.bottom * scaleY).roundToInt().coerceIn(top + 1, bitmapHeight)
            val scaledBounds = SomRect(left, top, right, bottom)

            val labelLen = "#${candidate.elementId}".length
            val badgeW = (labelLen * charWidth + horizPad).coerceAtMost(bitmapWidth)
            val badgeH = badgeHeight.coerceAtMost(bitmapHeight)

            val badgeRect = placeNonOverlappingBadge(
                elementBounds = scaledBounds,
                badgeW = badgeW,
                badgeH = badgeH,
                bitmapWidth = bitmapWidth,
                bitmapHeight = bitmapHeight,
                occupied = placedBadges
            )
            placedBadges.add(badgeRect)

            val category = when {
                candidate.isEditable -> SomCategory.EDITABLE
                candidate.isChecked != null -> SomCategory.CHECKABLE
                candidate.isClickable -> SomCategory.CLICKABLE
                else -> SomCategory.SCROLLABLE
            }
            val colorArgb = BADGE_PALETTE[idx % BADGE_PALETTE.size]
            result.add(
                SomMark(
                    elementId = candidate.elementId,
                    bounds = scaledBounds,
                    badgeRect = badgeRect,
                    category = category,
                    colorArgb = colorArgb
                )
            )
        }
        return result
    }

    private fun placeNonOverlappingBadge(
        elementBounds: SomRect,
        badgeW: Int,
        badgeH: Int,
        bitmapWidth: Int,
        bitmapHeight: Int,
        occupied: List<SomRect>
    ): SomRect {
        fun clamped(x: Int, y: Int): SomRect {
            val l = x.coerceIn(0, (bitmapWidth - badgeW).coerceAtLeast(0))
            val t = y.coerceIn(0, (bitmapHeight - badgeH).coerceAtLeast(0))
            return SomRect(l, t, l + badgeW, t + badgeH)
        }

        val candidates = listOf(
            // 1. Левый верхний угол элемента
            clamped(elementBounds.left, elementBounds.top),
            // 2. Правый верхний угол элемента
            clamped(elementBounds.right - badgeW, elementBounds.top),
            // 3. Левый нижний угол элемента
            clamped(elementBounds.left, elementBounds.bottom - badgeH),
            // 4. Правый нижний угол элемента
            clamped(elementBounds.right - badgeW, elementBounds.bottom - badgeH),
            // 5. Над верхним краем элемента
            clamped(elementBounds.left, elementBounds.top - badgeH - 2),
            // 6. Центр элемента
            clamped(
                elementBounds.left + (elementBounds.width - badgeW) / 2,
                elementBounds.top + (elementBounds.height - badgeH) / 2
            )
        )
        for (pos in candidates) {
            if (occupied.none { it.intersects(pos) }) {
                return pos
            }
        }
        // Если вокруг плотный тулбар — сдвигаем чуть вниз от первого свободного слота.
        val base = candidates.first()
        for (step in 1..4) {
            val shiftedDown = clamped(base.left, base.top + (badgeH + 2) * step)
            if (occupied.none { it.intersects(shiftedDown) }) return shiftedDown
            val shiftedRight = clamped(base.left + (badgeW + 2) * step, base.top)
            if (occupied.none { it.intersects(shiftedRight) }) return shiftedRight
        }
        return base
    }

    internal fun computeTargetSize(
        width: Int,
        height: Int,
        maxDimension: Int = MAX_SOM_DIMENSION
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val longest = maxOf(width, height)
        if (longest <= maxDimension) return width to height
        val ratio = maxDimension.toFloat() / longest.toFloat()
        return (width * ratio).roundToInt().coerceAtLeast(1) to
                (height * ratio).roundToInt().coerceAtLeast(1)
    }

    internal fun buildSomCaption(markedCount: Int): String =
        "$SOM_MESSAGE_PREFIX На скриншоте размечено $markedCount интерактивных " +
                "элементов цветными бирками #id. Номера на бирках совпадают с " +
                "element_id из последнего ui_inspect — используй их в ui_click, " +
                "ui_long_click и ui_type."

    internal fun isSomTaggedMessage(
        role: String,
        textParts: List<String>,
        hasImagePart: Boolean
    ): Boolean =
        role == "user" &&
                hasImagePart &&
                textParts.any { it.startsWith(SOM_MESSAGE_PREFIX) }

    /**
     * Формирует стандартное OpenAI-совместимое user-сообщение с SoM-скриншотом,
     * которое безопасно дописывается сразу после всех ответов `role="tool"`.
     */
    fun buildSomUserMessage(dataUrl: String, markedCount: Int): JSONObject {
        val content = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("type", "text")
                    put("text", buildSomCaption(markedCount))
                }
            )
            put(
                JSONObject().apply {
                    put("type", "image_url")
                    put(
                        "image_url",
                        JSONObject().apply {
                            put("url", dataUrl)
                        }
                    )
                }
            )
        }
        return JSONObject().apply {
            put("role", "user")
            put("content", content)
        }
    }

    /**
     * Заменяет устаревшие base64-скриншоты Set-of-Mark в истории [messages]
     * на компактную текстовую заглушку, чтобы многошаговый Live-прогон
     * отправлял модели только самый свежий кадр экрана.
     */
    fun pruneOldSomImages(messages: JSONArray): Int {
        var pruned = 0
        for (i in 0 until messages.length()) {
            val msg = messages.optJSONObject(i) ?: continue
            if (isSomMessageObject(msg)) {
                msg.put("content", SOM_PRUNED_PLACEHOLDER)
                pruned++
            }
        }
        return pruned
    }

    /** Проверяет, есть ли сейчас в истории хотя бы один активный SoM-скриншот. */
    fun hasActiveSomImage(messages: JSONArray): Boolean {
        for (i in 0 until messages.length()) {
            val msg = messages.optJSONObject(i) ?: continue
            if (isSomMessageObject(msg)) return true
        }
        return false
    }

    private fun isSomMessageObject(msg: JSONObject): Boolean {
        val role = msg.optString("role")
        val content = msg.opt("content") as? JSONArray ?: return false
        val textParts = mutableListOf<String>()
        var hasImagePart = false
        for (j in 0 until content.length()) {
            val part = content.optJSONObject(j) ?: continue
            when (part.optString("type")) {
                "text" -> textParts += part.optString("text")
                "image_url" -> hasImagePart = true
            }
        }
        return isSomTaggedMessage(role, textParts, hasImagePart)
    }
}
