package com.runner.app.service

import android.content.Context
import android.content.Intent
import com.runner.app.data.MacroActionType
import com.runner.app.data.MacroParamResolver
import com.runner.app.data.MacroStep
import com.runner.app.data.UiMacro
import com.runner.app.ui.LiveAgentManager
import com.runner.app.util.AppLocale
import com.runner.app.util.tr
import kotlinx.coroutines.delay
import kotlin.math.hypot

/**
 * Pure-Kotlin снимок элемента экрана (без `android.graphics.Rect`) для
 * детерминированного сопоставления и JVM юнит-тестов.
 */
data class MacroNodeSnapshot(
    val id: Int,
    val viewId: String = "",
    val text: String = "",
    val description: String = "",
    val className: String = "",
    val centerX: Float = 0f,
    val centerY: Float = 0f,
    val screenWidth: Int = 1080,
    val screenHeight: Int = 2400,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isScrollable: Boolean = false
) {
    val relX: Float get() = if (screenWidth > 0) (centerX / screenWidth).coerceIn(0f, 1f) else 0f
    val relY: Float get() = if (screenHeight > 0) (centerY / screenHeight).coerceIn(0f, 1f) else 0f
}

/**
 * Детерминированный матчер UI-элементов для шагов макроса (0 токенов).
 *
 * Приоритет:
 * 1. Точное совпадение `viewId` + совпадение текста/описания (для списков с одинаковыми viewId).
 * 2. Точное совпадение `viewId` (при нескольких — ближайший к записанным `(relX, relY)`).
 * 3. Точное совпадение `text` или `contentDesc` (без учёта регистра).
 * 4. Частичное совпадение `text` / `contentDesc` (от 3 символов) с бонусом за тип элемента.
 *
 * Важно: относительные координаты используются как фолбэк ТОЛЬКО для безымянных
 * элементов (где при записи не было ни `viewId`, ни `text`, ни `contentDesc`).
 * Если известная кнопка исчезла из-за смены интерфейса, мы НЕ тыкаем вслепую,
 * а передаём шаг в self-healing Live-агенту.
 */
object MacroElementMatcher {

    data class Match(
        val nodeId: Int,
        val score: Int,
        val reason: String
    )

    fun findBestMatch(step: MacroStep, nodes: List<MacroNodeSnapshot>): Match? {
        if (nodes.isEmpty()) return null
        val wantId = step.viewId.trim()
        val wantIdShort = wantId.substringAfterLast('/', missingDelimiterValue = "")
        val wantText = step.text.trim()
        val wantDesc = step.contentDesc.trim()
        val wantEdit = step.type == MacroActionType.TYPE_TEXT

        var bestNode: MacroNodeSnapshot? = null
        var bestScore = 0
        var bestDist = Float.MAX_VALUE
        var bestReason = ""

        for (node in nodes) {
            var score = 0
            var reason = ""

            val idExact = wantId.isNotEmpty() && (
                node.viewId.equals(wantId, ignoreCase = true) ||
                    (wantIdShort.isNotEmpty() && node.viewId.substringAfterLast('/', "").equals(wantIdShort, ignoreCase = true))
                )
            val textExact = wantText.isNotEmpty() && (
                node.text.equals(wantText, ignoreCase = true) ||
                    node.description.equals(wantText, ignoreCase = true)
                )
            val descExact = wantDesc.isNotEmpty() && (
                node.description.equals(wantDesc, ignoreCase = true) ||
                    node.text.equals(wantDesc, ignoreCase = true)
                )

            when {
                idExact && (textExact || descExact) -> {
                    score = 100
                    reason = "viewId+label"
                }
                idExact -> {
                    // Если у шага был записан конкретный текст (например, имя контакта в списке),
                    // а у этого элемента текст совсем другой — не кликаем по чужому элементу списка!
                    val hasDynamicListConflict = wantText.isNotEmpty() &&
                        !wantEdit &&
                        node.text.isNotEmpty() &&
                        !node.text.contains(wantText, ignoreCase = true) &&
                        !wantText.contains(node.text, ignoreCase = true)
                    if (!hasDynamicListConflict) {
                        score = 85
                        reason = "viewId"
                    }
                }
                textExact || descExact -> {
                    score = 75
                    reason = if (textExact) "text" else "contentDesc"
                }
                else -> {
                    val label = wantText.ifBlank { wantDesc }
                    if (label.length >= 3) {
                        val partial = node.text.contains(label, ignoreCase = true) ||
                            node.description.contains(label, ignoreCase = true)
                        if (partial) {
                            score = 55
                            reason = "partial_label"
                        }
                    }
                }
            }

            if (score <= 0) continue

            // Небольшие бонусы за совпадение интерактивности и класса.
            if (wantEdit && node.isEditable) score += 10
            if (!wantEdit && node.isClickable) score += 5
            if (step.className.isNotEmpty() && node.className.equals(step.className, ignoreCase = true)) {
                score += 3
            }

            val dist = if (step.relX != null && step.relY != null) {
                hypot((node.relX - step.relX).toDouble(), (node.relY - step.relY).toDouble()).toFloat()
            } else {
                0f
            }

            if (score > bestScore || (score == bestScore && dist < bestDist)) {
                bestScore = score
                bestDist = dist
                bestNode = node
                bestReason = reason
            }
        }

        val winner = bestNode ?: return null
        return Match(nodeId = winner.id, score = bestScore, reason = bestReason)
    }

    /**
     * Проверяет, безопасно ли откатиться на относительные координаты `(relX, relY)`:
     * только для безымянных кликов в том же самом приложении.
     */
    fun canFallbackToCoordinates(step: MacroStep, activePackage: String): Boolean {
        if (step.type != MacroActionType.CLICK && step.type != MacroActionType.LONG_CLICK) return false
        if (step.hasSemanticAnchor()) return false
        if (step.relX == null || step.relY == null) return false
        if (step.packageName.isNotEmpty() &&
            activePackage.isNotEmpty() &&
            !activePackage.equals(step.packageName, ignoreCase = true)
        ) {
            return false
        }
        return true
    }
}

sealed class MacroPlayResult {
    data class Completed(
        val macro: UiMacro,
        val executedSteps: Int,
        val elapsedMs: Long
    ) : MacroPlayResult()

    data class NeedsSelfHealing(
        val macro: UiMacro,
        val failedStepIndex: Int,
        val totalSteps: Int,
        val failedStep: MacroStep,
        val reason: String,
        val completedDescriptions: List<String>,
        val remainingSteps: List<MacroStep>,
        val resolvedParams: Map<String, String>
    ) : MacroPlayResult()

    data class Stopped(val reason: String) : MacroPlayResult()

    data class SecurityBlocked(val reason: String) : MacroPlayResult()

    data class Error(val message: String) : MacroPlayResult()
}

/**
 * Детерминированный проигрыватель UI-макросов без расхода LLM-токенов.
 * При поломке шага (изменился интерфейс, появилось всплывающее окно) возвращает
 * [MacroPlayResult.NeedsSelfHealing], чтобы Live-агент подхватил и довёл сценарий.
 */
object MacroPlayer {

    private const val ELEMENT_POLL_TIMEOUT_MS = 3_500L
    private const val ELEMENT_POLL_INTERVAL_MS = 320L
    private const val APP_LAUNCH_TIMEOUT_MS = 4_200L
    private const val DEFAULT_SETTLE_DELAY_MS = 420L

    suspend fun play(
        context: Context,
        macro: UiMacro,
        paramValues: Map<String, String>,
        sessionId: String = "",
        shouldStop: () -> Boolean = { false },
        onStopRequested: (() -> Unit)? = null
    ): MacroPlayResult {
        val service = RunnerAccessibilityService.instance
            ?: return MacroPlayResult.Error(
                tr(
                    "Служба Спецвозможностей Runner выключена. Включите её в настройках Live-режима.",
                    "Runner Accessibility Service is off. Enable it in Live mode settings."
                )
            )

        if (macro.steps.isEmpty()) {
            return MacroPlayResult.Error(tr("В макросе нет шагов.", "Macro has no steps."))
        }

        val resolvedSteps = macro.steps.map { MacroParamResolver.resolveStep(it, paramValues) }
        val startedAt = System.currentTimeMillis()
        val completedDescriptions = mutableListOf<String>()
        val total = resolvedSteps.size

        LiveAgentManager.start(
            context = context,
            totalSteps = total,
            onStop = onStopRequested,
            sessionId = sessionId
        )

        try {
            for (index in resolvedSteps.indices) {
                if (shouldStop() || !LiveAgentManager.awaitResume()) {
                    val reason = tr("Остановлено пользователем", "Stopped by user")
                    LiveAgentManager.stop(reason)
                    return MacroPlayResult.Stopped(reason)
                }

                val step = resolvedSteps[index]
                val stepLabel = step.displaySummary()
                LiveAgentManager.updateStep(stepLabel, index + 1, total)

                when (val outcome = executeSingleStep(context, service, step, shouldStop)) {
                    is StepOutcome.Ok -> {
                        completedDescriptions += stepLabel
                        val settle = step.waitMs.takeIf { it > 0L } ?: DEFAULT_SETTLE_DELAY_MS
                        if (index < resolvedSteps.lastIndex && step.type != MacroActionType.WAIT) {
                            delay(settle.coerceIn(180L, 3_000L))
                        }
                    }

                    is StepOutcome.Stopped -> {
                        LiveAgentManager.stop(outcome.reason)
                        return MacroPlayResult.Stopped(outcome.reason)
                    }

                    is StepOutcome.SecurityBlocked -> {
                        LiveAgentManager.stop(outcome.reason)
                        return MacroPlayResult.SecurityBlocked(outcome.reason)
                    }

                    is StepOutcome.Failed -> {
                        // Не завершаем LiveAgentManager полностью: если подключится self-healing,
                        // Live-агент плавно перехватит тот же оверлей.
                        return MacroPlayResult.NeedsSelfHealing(
                            macro = macro,
                            failedStepIndex = index,
                            totalSteps = total,
                            failedStep = step,
                            reason = outcome.reason,
                            completedDescriptions = completedDescriptions,
                            remainingSteps = resolvedSteps.subList(index, resolvedSteps.size),
                            resolvedParams = paramValues
                        )
                    }
                }
            }

            val elapsed = System.currentTimeMillis() - startedAt
            LiveAgentManager.finish(
                tr("Макрос «${macro.name}» выполнен", "Macro \"${macro.name}\" completed")
            )
            return MacroPlayResult.Completed(
                macro = macro,
                executedSteps = total,
                elapsedMs = elapsed
            )
        } catch (t: Throwable) {
            val msg = t.localizedMessage ?: t.javaClass.simpleName
            LiveAgentManager.stop(tr("Сбой макроса: $msg", "Macro failed: $msg"))
            return MacroPlayResult.Error(msg)
        }
    }

    /**
     * Строит точечный промпт для Live-агента, когда детерминированный шаг макроса
     * упал (интерфейс поменялся, вылез баннер или элемент переименовали).
     */
    fun buildSelfHealingPrompt(failure: MacroPlayResult.NeedsSelfHealing): String {
        val remainingText = failure.remainingSteps.mapIndexed { offset, step ->
            val num = failure.failedStepIndex + offset + 1
            val details = buildList {
                if (step.packageName.isNotEmpty()) add("app=${step.packageName}")
                if (step.viewId.isNotEmpty()) add("id=${step.viewId.substringAfterLast('/')}")
                if (step.text.isNotEmpty()) add("text=\"${step.text}\"")
                if (step.contentDesc.isNotEmpty()) add("desc=\"${step.contentDesc}\"")
                if (step.inputValue.isNotEmpty()) add("input=\"${step.inputValue}\"")
                if (step.scrollDirection.isNotEmpty()) add("dir=${step.scrollDirection}")
            }.joinToString(", ")
            "$num. ${step.type.wireName} — ${step.displaySummary()}" +
                if (details.isNotEmpty()) " ($details)" else ""
        }.joinToString("\n")

        val doneSummary = if (failure.completedDescriptions.isEmpty()) {
            tr("нет", "none")
        } else {
            failure.completedDescriptions.joinToString(" -> ")
        }

        return if (AppLocale.isEnglish) {
            buildString {
                appendLine("Self-healing macro \"${failure.macro.name}\".")
                if (failure.macro.description.isNotBlank()) {
                    appendLine("Goal: ${failure.macro.description}")
                }
                appendLine("Already completed: $doneSummary")
                appendLine(
                    "Deterministic playback failed at step ${failure.failedStepIndex + 1}/${failure.totalSteps} " +
                        "(${failure.failedStep.displaySummary()}): ${failure.reason}."
                )
                appendLine("Inspect the current screen right now (ui_inspect), recover from the UI change or popup, and finish the remaining steps:")
                append(remainingText)
            }
        } else {
            buildString {
                appendLine("Восстановление (self-healing) макроса «${failure.macro.name}».")
                if (failure.macro.description.isNotBlank()) {
                    appendLine("Цель: ${failure.macro.description}")
                }
                appendLine("Уже выполнено: $doneSummary")
                appendLine(
                    "Детерминированный шаг ${failure.failedStepIndex + 1}/${failure.totalSteps} " +
                        "(«${failure.failedStep.displaySummary()}») не сработал: ${failure.reason}."
                )
                appendLine("Сразу проверь текущий экран через ui_inspect, разберись, что изменилось (всплывающее окно, другой экран или переименованная кнопка), и доведи оставшиеся шаги до конца:")
                append(remainingText)
            }
        }
    }

    private sealed class StepOutcome {
        object Ok : StepOutcome()
        data class Failed(val reason: String) : StepOutcome()
        data class Stopped(val reason: String) : StepOutcome()
        data class SecurityBlocked(val reason: String) : StepOutcome()
    }

    private suspend fun executeSingleStep(
        context: Context,
        service: RunnerAccessibilityService,
        step: MacroStep,
        shouldStop: () -> Boolean
    ): StepOutcome {
        return when (step.type) {
            MacroActionType.OPEN_APP -> executeOpenApp(context, service, step.packageName, shouldStop)

            MacroActionType.CLICK,
            MacroActionType.LONG_CLICK,
            MacroActionType.TYPE_TEXT -> executeTargetAction(service, step, shouldStop)

            MacroActionType.SCROLL -> {
                if (step.packageName.isNotEmpty()) LiveAgentManager.setTargetPackage(step.packageName)
                when (val res = service.scrollScreen(step.scrollDirection.ifBlank { "down" })) {
                    is RunnerAccessibilityService.ActionResult.Success -> StepOutcome.Ok
                    is RunnerAccessibilityService.ActionResult.Error -> StepOutcome.Failed(res.message)
                }
            }

            MacroActionType.BACK -> {
                when (val res = service.performSystemAction("back")) {
                    is RunnerAccessibilityService.ActionResult.Success -> StepOutcome.Ok
                    is RunnerAccessibilityService.ActionResult.Error -> StepOutcome.Failed(res.message)
                }
            }

            MacroActionType.HOME -> {
                LiveAgentManager.setTargetPackage("")
                when (val res = service.performSystemAction("home")) {
                    is RunnerAccessibilityService.ActionResult.Success -> StepOutcome.Ok
                    is RunnerAccessibilityService.ActionResult.Error -> StepOutcome.Failed(res.message)
                }
            }

            MacroActionType.WAIT -> {
                val ms = step.waitMs.coerceIn(100L, 5_000L)
                delay(ms)
                StepOutcome.Ok
            }
        }
    }

    private suspend fun executeOpenApp(
        context: Context,
        service: RunnerAccessibilityService,
        packageName: String,
        shouldStop: () -> Boolean
    ): StepOutcome {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) {
            return StepOutcome.Failed(tr("Не указан пакет приложения", "App package is empty"))
        }
        if (RunnerAccessibilityService.isSensitivePackageName(pkg)) {
            return StepOutcome.SecurityBlocked(
                tr(
                    "Запуск чувствительного приложения ($pkg) заблокирован из соображений безопасности.",
                    "Launching sensitive app ($pkg) is blocked for security."
                )
            )
        }
        LiveAgentManager.setTargetPackage(pkg)
        if (VirtualDisplayManager.isActive) {
            val bgRes = VirtualDisplayManager.launchPackageOnDisplay(context, pkg)
            bgRes.onFailure { err ->
                return StepOutcome.Failed(err.localizedMessage ?: "am start failed")
            }
        } else {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                ?: return StepOutcome.Failed(
                    tr("Приложение $pkg не установлено", "App $pkg is not installed")
                )
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            runCatching { context.startActivity(launchIntent) }.onFailure { err ->
                return StepOutcome.Failed(err.localizedMessage ?: "startActivity failed")
            }
        }

        val deadline = System.currentTimeMillis() + APP_LAUNCH_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (shouldStop() || !LiveAgentManager.isExecuting) {
                return StepOutcome.Stopped(tr("Остановлено пользователем", "Stopped by user"))
            }
            when (val dump = service.dumpScreenHierarchy()) {
                is RunnerAccessibilityService.ScreenInspectionResult.SecurityBlocked ->
                    return StepOutcome.SecurityBlocked(dump.reason)
                is RunnerAccessibilityService.ScreenInspectionResult.Success -> {
                    if (dump.packageName.equals(pkg, ignoreCase = true)) {
                        return StepOutcome.Ok
                    }
                }
                is RunnerAccessibilityService.ScreenInspectionResult.Error -> Unit
            }
            delay(ELEMENT_POLL_INTERVAL_MS)
        }
        // Даже если пакет сменился на внутренний splash/dialog, проверим на следующем шаге.
        return StepOutcome.Ok
    }

    private suspend fun executeTargetAction(
        service: RunnerAccessibilityService,
        step: MacroStep,
        shouldStop: () -> Boolean
    ): StepOutcome {
        if (step.packageName.isNotEmpty()) {
            LiveAgentManager.setTargetPackage(step.packageName)
        }
        val deadline = System.currentTimeMillis() + ELEMENT_POLL_TIMEOUT_MS
        var lastActivePackage: String
        var lastScreenWidth: Int
        var lastScreenHeight: Int

        while (true) {
            if (shouldStop() || !LiveAgentManager.isExecuting) {
                return StepOutcome.Stopped(tr("Остановлено пользователем", "Stopped by user"))
            }

            when (val dump = service.dumpScreenHierarchy()) {
                is RunnerAccessibilityService.ScreenInspectionResult.SecurityBlocked ->
                    return StepOutcome.SecurityBlocked(dump.reason)

                is RunnerAccessibilityService.ScreenInspectionResult.Error -> {
                    if (System.currentTimeMillis() >= deadline) {
                        return StepOutcome.Failed(dump.message)
                    }
                }

                is RunnerAccessibilityService.ScreenInspectionResult.Success -> {
                    lastActivePackage = dump.packageName
                    lastScreenWidth = dump.screenWidth
                    lastScreenHeight = dump.screenHeight

                    val snapshots = dump.nodes.map { n ->
                        MacroNodeSnapshot(
                            id = n.id,
                            viewId = n.viewId,
                            text = n.text,
                            description = n.description,
                            className = n.type,
                            centerX = n.bounds.exactCenterX(),
                            centerY = n.bounds.exactCenterY(),
                            screenWidth = dump.screenWidth,
                            screenHeight = dump.screenHeight,
                            isClickable = n.isClickable,
                            isEditable = n.isEditable,
                            isScrollable = n.isScrollable
                        )
                    }

                    val match = MacroElementMatcher.findBestMatch(step, snapshots)
                    if (match != null) {
                        val actionRes = when (step.type) {
                            MacroActionType.CLICK -> service.clickElement(match.nodeId)
                            MacroActionType.LONG_CLICK -> service.longClickElement(match.nodeId)
                            MacroActionType.TYPE_TEXT -> service.inputText(
                                elementId = match.nodeId,
                                text = step.inputValue,
                                clearFirst = true,
                                submit = false
                            )
                            else -> RunnerAccessibilityService.ActionResult.Error("Unsupported step")
                        }
                        return when (actionRes) {
                            is RunnerAccessibilityService.ActionResult.Success -> StepOutcome.Ok
                            is RunnerAccessibilityService.ActionResult.Error -> StepOutcome.Failed(actionRes.message)
                        }
                    }

                    if (System.currentTimeMillis() >= deadline) break
                }
            }
            delay(ELEMENT_POLL_INTERVAL_MS)
        }

        // Последняя попытка: относительные координаты ТОЛЬКО для безымянных элементов
        // в том же приложении.
        if (lastScreenWidth > 0 &&
            lastScreenHeight > 0 &&
            MacroElementMatcher.canFallbackToCoordinates(step, lastActivePackage)
        ) {
            val x = (step.relX ?: 0f) * lastScreenWidth
            val y = (step.relY ?: 0f) * lastScreenHeight
            val res = if (step.type == MacroActionType.LONG_CLICK) {
                service.longClickCoordinates(x, y)
            } else {
                service.clickCoordinates(x, y)
            }
            return when (res) {
                is RunnerAccessibilityService.ActionResult.Success -> StepOutcome.Ok
                is RunnerAccessibilityService.ActionResult.Error -> StepOutcome.Failed(res.message)
            }
        }

        val targetDesc = step.primaryLabel().ifBlank { step.viewId.ifBlank { step.type.wireName } }
        return StepOutcome.Failed(
            tr(
                "Элемент «$targetDesc» не найден на экране ($lastActivePackage)",
                "Element \"$targetDesc\" not found on screen ($lastActivePackage)"
            )
        )
    }
}
