package com.runner.app.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.runner.app.service.RunnerRecognitionService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Описание системного голоса для озвучки.
 */
data class VoiceOption(
    val name: String,
    val displayName: String,
    val locale: String
)

/**
 * Менеджер голосовых функций: распознавание речи (STT) и синтез речи (TTS)
 * через стандартные системные службы Android.
 */
class VoiceManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isDestroyed = false

    // --- Speech To Text (STT) ---

    private var speechRecognizer: SpeechRecognizer? = null
    private var listeningToken: Long = 0L
    private var finishCleanupRunnable: Runnable? = null
    private var restartListeningRunnable: Runnable? = null
    private var idleTimeoutRunnable: Runnable? = null

    private var continuousModeActive: Boolean = false
    private var stoppingByUser: Boolean = false
    private var recognizerCycleActive: Boolean = false
    private var sessionInitialText: String = ""
    private val committedSegments = mutableListOf<String>()
    private var latestPartialSegment: String = ""
    private var consecutiveRecoverableErrors: Int = 0
    private var sessionOnPartial: ((String) -> Unit)? = null
    private var sessionOnFinal: ((String) -> Unit)? = null
    private var sessionOnError: ((String) -> Unit)? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    fun isRecognitionAvailable(): Boolean =
        RunnerRecognitionService.findExternalRecognitionService(context) != null ||
                SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Запускает распознавание речи.
     * В режиме [continuous] (по умолчанию) микрофон не отключается при паузах и молчании:
     * фразы накапливаются и форматируются, пока пользователь сам не остановит запись
     * или не сработает защитный лимит полной тишины (5 минут).
     */
    fun startListening(
        onPartialResult: (String) -> Unit = {},
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit,
        initialText: String = "",
        continuous: Boolean = true
    ) {
        mainHandler.post {
            if (isDestroyed) return@post
            if (!isRecognitionAvailable()) {
                onError(tr("Голосовой ввод недоступен на этом устройстве", "Voice input is unavailable on this device"))
                return@post
            }

            stopListeningInternal()
            val token = ++listeningToken
            continuousModeActive = continuous
            sessionInitialText = initialText.trim()
            committedSegments.clear()
            latestPartialSegment = ""
            consecutiveRecoverableErrors = 0
            sessionOnPartial = onPartialResult
            sessionOnFinal = onFinalResult
            sessionOnError = onError

            _isListening.value = true
            resetIdleTimeout(token)
            launchRecognizerCycle(token = token, recreate = true)
        }
    }

    private fun buildRecognizerIntent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            val langTag = AppLocale.activeLocale().toLanguageTag()
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Увеличиваем порог паузы перед разбиением фразы на сегмент.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 10_000L)
            // Android 13+ (API 33): нативное форматирование и пунктуация от системного STT.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(
                    RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                    RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY
                )
            }
        }

    private fun launchRecognizerCycle(token: Long, recreate: Boolean) {
        if (isDestroyed || token != listeningToken) return
        try {
            val existing = speechRecognizer
            val activeRecognizer: SpeechRecognizer = if (recreate || existing == null) {
                existing?.let { old ->
                    runCatching { old.cancel() }
                    runCatching { old.destroy() }
                }
                // Явно выбираем внешнюю системную службу распознавания, чтобы
                // при назначении Runner ассистентом по умолчанию не привязываться
                // к собственному RunnerRecognitionService.
                val externalService = RunnerRecognitionService.findExternalRecognitionService(context)
                val created = if (externalService != null) {
                    SpeechRecognizer.createSpeechRecognizer(context, externalService)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(context)
                }
                created.setRecognitionListener(createRecognitionListener(token, created))
                speechRecognizer = created
                created
            } else {
                existing
            }

            activeRecognizer.startListening(buildRecognizerIntent())
            recognizerCycleActive = true
            _isListening.value = true
        } catch (e: Exception) {
            val errCb = sessionOnError
            deliverFinalAndCleanup(deliverIfAny = true)
            errCb?.invoke(
                tr(
                    "Не удалось запустить распознавание: ${e.message}",
                    "Failed to start speech recognition: ${e.message}"
                )
            )
        }
    }

    private fun createRecognitionListener(
        token: Long,
        recognizer: SpeechRecognizer
    ): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (token != listeningToken || speechRecognizer !== recognizer) return
            _isListening.value = true
        }

        override fun onBeginningOfSpeech() {
            if (token != listeningToken || speechRecognizer !== recognizer) return
            consecutiveRecoverableErrors = 0
            resetIdleTimeout(token)
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (token != listeningToken || speechRecognizer !== recognizer) return
            _rmsLevel.value = rmsdB.coerceIn(0f, 10f)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            if (token != listeningToken || speechRecognizer !== recognizer) return
            _rmsLevel.value = 0f
            // В непрерывном режиме не выключаем UI записи на паузах:
            // после доставки сегмента прослушивание плавно продолжится.
            if (!continuousModeActive) {
                _isListening.value = false
            }
        }

        override fun onError(error: Int) {
            if (token != listeningToken || speechRecognizer !== recognizer) return
            recognizerCycleActive = false

            // Сохраняем всё, что успело прийти в partial до сбоя/таймаута.
            commitLatestPartialIfPresent()

            val isSilenceError = error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            val isTransientBusy = error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_CLIENT

            if (stoppingByUser && (isSilenceError || isTransientBusy)) {
                deliverFinalAndCleanup(deliverIfAny = true)
                return
            }

            if (continuousModeActive && isSilenceError) {
                consecutiveRecoverableErrors = 0
                emitCurrentPreview()
                scheduleRestartCycle(token = token, recreate = false, delayMs = 200L)
                return
            }

            if (continuousModeActive && isTransientBusy && consecutiveRecoverableErrors < MAX_TRANSIENT_RETRIES) {
                consecutiveRecoverableErrors++
                emitCurrentPreview()
                scheduleRestartCycle(
                    token = token,
                    recreate = true,
                    delayMs = 300L * consecutiveRecoverableErrors
                )
                return
            }

            if (!continuousModeActive && isSilenceError) {
                deliverFinalAndCleanup(deliverIfAny = true)
                return
            }

            val errCb = sessionOnError
            deliverFinalAndCleanup(deliverIfAny = true)
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> tr("Ошибка аудио", "Audio recording error")
                SpeechRecognizer.ERROR_CLIENT -> tr("Ошибка клиента распознавания", "Speech recognizer client error")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> tr("Требуется разрешение на запись аудио", "Microphone permission required")
                SpeechRecognizer.ERROR_NETWORK -> tr("Ошибка сети", "Network error")
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> tr("Таймаут сети", "Network timeout")
                SpeechRecognizer.ERROR_NO_MATCH -> tr("Речь не распознана", "No speech recognized")
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> tr("Служба распознавания занята", "Speech recognizer is busy")
                SpeechRecognizer.ERROR_SERVER -> tr("Ошибка сервера", "Server error")
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> tr("Время ожидания речи истекло", "Speech input timed out")
                else -> tr("Ошибка распознавания ($error)", "Speech recognition error ($error)")
            }
            if (!isSilenceError) {
                errCb?.invoke(message)
            }
        }

        override fun onResults(results: Bundle?) {
            if (token != listeningToken || speechRecognizer !== recognizer) return
            recognizerCycleActive = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val segment = matches?.firstOrNull()?.trim().orEmpty()
            if (segment.isNotBlank()) {
                committedSegments.add(segment)
                latestPartialSegment = ""
                consecutiveRecoverableErrors = 0
                resetIdleTimeout(token)
            } else {
                commitLatestPartialIfPresent()
            }

            if (continuousModeActive) {
                emitCurrentPreview()
                scheduleRestartCycle(token = token, recreate = false, delayMs = 150L)
            } else {
                deliverFinalAndCleanup(deliverIfAny = true)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (token != listeningToken || speechRecognizer !== recognizer) return
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotBlank()) {
                latestPartialSegment = partial
                consecutiveRecoverableErrors = 0
                resetIdleTimeout(token)
                emitCurrentPreview()
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun commitLatestPartialIfPresent() {
        val pending = latestPartialSegment.trim()
        if (pending.isNotBlank()) {
            committedSegments.add(pending)
            latestPartialSegment = ""
        }
    }

    private fun emitCurrentPreview() {
        val merged = mergeVoiceTranscript(
            initialPrefix = sessionInitialText,
            committedSegments = committedSegments,
            activePartial = latestPartialSegment,
            finalize = false
        )
        if (merged.isNotBlank()) {
            sessionOnPartial?.invoke(merged)
        }
    }

    private fun scheduleRestartCycle(token: Long, recreate: Boolean, delayMs: Long) {
        clearRestartRunnable()
        val runnable = Runnable {
            if (isDestroyed || token != listeningToken || !continuousModeActive) return@Runnable
            launchRecognizerCycle(token = token, recreate = recreate)
        }
        restartListeningRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun resetIdleTimeout(token: Long) {
        clearIdleTimeout()
        if (!continuousModeActive) return
        val runnable = Runnable {
            if (isDestroyed || token != listeningToken || !continuousModeActive) return@Runnable
            Log.i(TAG, "Защитный автостоп диктовки после 5 минут тишины")
            stopListening()
        }
        idleTimeoutRunnable = runnable
        mainHandler.postDelayed(runnable, MAX_IDLE_SILENCE_MS)
    }

    /**
     * Завершает запись речи, давая распознавателю доставить последний `onResults`
     * и отдавая итоговый отформатированный текст в `onFinalResult`.
     */
    fun stopListening() {
        mainHandler.post {
            val wasActive = _isListening.value || continuousModeActive || speechRecognizer != null
            if (!wasActive) return@post

            continuousModeActive = false
            stoppingByUser = true
            clearRestartRunnable()
            clearIdleTimeout()
            _isListening.value = false
            _rmsLevel.value = 0f

            val current = speechRecognizer
            val activeToken = listeningToken
            if (current == null || !recognizerCycleActive) {
                deliverFinalAndCleanup(deliverIfAny = true)
                return@post
            }
            try {
                current.stopListening()
            } catch (_: Exception) {
                deliverFinalAndCleanup(deliverIfAny = true)
                return@post
            }
            clearFinishTimeout()
            val cleanup = Runnable {
                if (activeToken == listeningToken && speechRecognizer === current) {
                    deliverFinalAndCleanup(deliverIfAny = true)
                }
            }
            finishCleanupRunnable = cleanup
            mainHandler.postDelayed(cleanup, 1200L)
        }
    }

    /** Немедленно отменяет запись речи (свайп влево / кнопка «Отмена») без доставки результатов. */
    fun cancelListening() {
        mainHandler.post {
            listeningToken++
            stopListeningInternal()
        }
    }

    private fun deliverFinalAndCleanup(deliverIfAny: Boolean) {
        commitLatestPartialIfPresent()
        val finalCb = sessionOnFinal
        val hadSpokenContent = committedSegments.isNotEmpty()
        val finalText = if (deliverIfAny && hadSpokenContent) {
            mergeVoiceTranscript(
                initialPrefix = sessionInitialText,
                committedSegments = committedSegments,
                activePartial = "",
                finalize = true
            )
        } else {
            ""
        }
        stopListeningInternal()
        if (deliverIfAny && finalText.isNotBlank()) {
            finalCb?.invoke(finalText)
        }
    }

    private fun clearFinishTimeout() {
        finishCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
        finishCleanupRunnable = null
    }

    private fun clearRestartRunnable() {
        restartListeningRunnable?.let { mainHandler.removeCallbacks(it) }
        restartListeningRunnable = null
    }

    private fun clearIdleTimeout() {
        idleTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        idleTimeoutRunnable = null
    }

    private fun stopListeningInternal() {
        clearFinishTimeout()
        clearRestartRunnable()
        clearIdleTimeout()
        continuousModeActive = false
        stoppingByUser = false
        recognizerCycleActive = false
        sessionInitialText = ""
        committedSegments.clear()
        latestPartialSegment = ""
        consecutiveRecoverableErrors = 0
        sessionOnPartial = null
        sessionOnFinal = null
        sessionOnError = null
        val current = speechRecognizer
        speechRecognizer = null
        if (current != null) {
            runCatching { current.cancel() }
            runCatching { current.destroy() }
        }
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    // --- Text To Speech (TTS) ---

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeUtteranceId = MutableStateFlow<String?>(null)
    val activeUtteranceId: StateFlow<String?> = _activeUtteranceId.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private var currentSpeed: Float = 1.0f
    private var currentPitch: Float = 1.0f
    private var currentVoiceName: String = ""

    private var onSpeechDoneCallback: (() -> Unit)? = null
    private var activeSessionLogicalId: String? = null
    private var activeSessionChunkIds: Set<String> = emptySet()
    private var activeSessionLastChunkId: String? = null

    /**
     * Фраза, которую попросили произнести до готовности движка.
     *
     * Раньше `speak()` в этом состоянии вызывал `initTts()` и выходил, а текст
     * выбрасывался: первый ответ после запуска приложения молча не озвучивался.
     * Инициализация TTS асинхронная и занимает секунды, так что это не редкий
     * случай, а обычный первый запуск.
     */
    private class PendingSpeech(
        val text: String,
        val utteranceId: String,
        val onDone: () -> Unit
    )

    private var pendingSpeech: PendingSpeech? = null
    private var isTtsInitializing = false

    init {
        mainHandler.post {
            if (!isDestroyed) {
                initTts()
            }
        }
    }

    fun setTtsParameters(speed: Float, pitch: Float, voiceName: String) {
        currentSpeed = speed
        currentPitch = pitch
        currentVoiceName = voiceName
        mainHandler.post {
            if (!isDestroyed) {
                applyTtsParameters()
            }
        }
    }

    private fun applyTtsParameters() {
        val engine = tts ?: return
        if (!isTtsReady) return
        try {
            engine.setSpeechRate(currentSpeed.coerceIn(0.5f, 2.5f))
            engine.setPitch(currentPitch.coerceIn(0.5f, 2.0f))
            if (currentVoiceName.isNotBlank()) {
                val matched = engine.voices?.firstOrNull { it.name == currentVoiceName }
                if (matched != null) {
                    engine.voice = matched
                }
            } else {
                try {
                    engine.defaultVoice?.let { engine.voice = it }
                    val locResult = engine.setLanguage(AppLocale.activeLocale())
                    if (locResult == TextToSpeech.LANG_MISSING_DATA || locResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.language = Locale.US
                    }
                } catch (e: Exception) {
                    // Настройки голоса не применились: озвучка будет звучать
                    // не так, как выбрал пользователь, и это стоит видеть в логе.
                    Log.w(TAG, "не удалось применить параметры TTS", e)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "движок TTS не принял параметры", e)
        }
    }

    private fun isGoogleTtsInstalled(): Boolean {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(GOOGLE_TTS_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(GOOGLE_TTS_PACKAGE, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun loadAvailableVoices() {
        val engine = tts ?: return
        try {
            val voices = engine.voices ?: return
            val currentLoc = AppLocale.activeLocale()
            val currentLang = currentLoc.language

            val filtered = voices.filter { v ->
                val l = v.locale.language
                l == currentLang || l == "ru" || l == "en"
            }

            val byLang = filtered.groupBy { v ->
                v.locale.getDisplayLanguage(currentLoc).replaceFirstChar { it.uppercase(currentLoc) }
            }

            val resultList = mutableListOf<VoiceOption>()
            val studioLabel = tr("Студийный", "Studio")
            val highLabel = tr("Качественный", "High")
            val standardLabel = tr("Стандартный", "Standard")

            byLang.forEach { (langName, vList) ->
                // Делим на категории: Студийный, Качественный, Стандартный
                // Отдаём приоритет голосам с v.quality >= Voice.QUALITY_HIGH
                val studioList = vList.filter { v ->
                    val lower = v.name.lowercase()
                    v.quality >= Voice.QUALITY_VERY_HIGH ||
                            lower.contains("studio") ||
                            lower.contains("wavenet") ||
                            (v.quality >= Voice.QUALITY_HIGH && lower.contains("network"))
                }.sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })

                val studioNames = studioList.map { it.name }.toSet()

                val highList = vList.filter { v ->
                    v.name !in studioNames && (
                        v.quality >= Voice.QUALITY_HIGH ||
                        !v.name.lowercase().contains("low")
                    )
                }.sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })

                val highNames = highList.map { it.name }.toSet()

                val standardList = vList.filter { v ->
                    v.name !in studioNames && v.name !in highNames
                }.sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })

                fun addTierVoices(tierList: List<Voice>, tierName: String) {
                    val count = tierList.size
                    tierList.forEachIndexed { index, voice ->
                        val suffix = if (count > 1) " ${index + 1}" else ""
                        val displayName = "$langName ($tierName$suffix)"
                        resultList.add(
                            VoiceOption(
                                name = voice.name,
                                displayName = displayName,
                                locale = voice.locale.getDisplayName(currentLoc)
                            )
                        )
                    }
                }

                addTierVoices(studioList, studioLabel)
                addTierVoices(highList, highLabel)
                addTierVoices(standardList, standardLabel)
            }

            val primaryLangName = currentLoc.getDisplayLanguage(currentLoc).replaceFirstChar { it.uppercase(currentLoc) }
            val primaryLocaleName = currentLoc.getDisplayName(currentLoc)
            _availableVoices.value = resultList.sortedWith(
                compareBy<VoiceOption> { option ->
                    val isCur = option.locale.startsWith(primaryLocaleName) || option.displayName.startsWith(primaryLangName)
                    val isRu = option.displayName.startsWith("Русский") || option.displayName.startsWith("Russian")
                    when {
                        isCur -> 0
                        isRu -> 1
                        else -> 2
                    }
                }.thenBy { option ->
                    when {
                        option.displayName.contains(studioLabel) -> 0
                        option.displayName.contains(highLabel) -> 1
                        else -> 2
                    }
                }.thenBy { it.displayName }
            )
        } catch (_: Exception) {}
    }

    private fun initTts() {
        // Повторный вход запрещён: инициализация асинхронная, а каждый новый
        // TextToSpeech — это ещё одна привязка к службе синтеза.
        if (isDestroyed || isTtsInitializing) return
        isTtsInitializing = true

        // Старый движок гасим обязательно. Без shutdown объекты копились при
        // каждом повторе инициализации и держали службу синтеза живой.
        try {
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null
        isTtsReady = false

        var createdEngine: TextToSpeech? = null
        val onInit = TextToSpeech.OnInitListener { status ->
            mainHandler.post {
                val engine = createdEngine
                // Если destroy() уже вызван или запущен другой экземпляр TTS —
                // гасим устаревший движок, чтобы не оставлять висящую привязку.
                if (isDestroyed || engine == null || engine !== tts) {
                    runCatching { engine?.shutdown() }
                    return@post
                }
                isTtsInitializing = false
                if (status == TextToSpeech.SUCCESS) {
                    isTtsReady = true
                    val result = engine.setLanguage(AppLocale.activeLocale())
                    if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.language = Locale.US
                    }
                    applyTtsParameters()
                    setupUtteranceListener(engine)
                    loadAvailableVoices()
                    // Текст, который просили озвучить до готовности движка,
                    // произносим сейчас — с уже применёнными скоростью и голосом.
                    flushPendingSpeech()
                } else {
                    isTtsReady = false
                    // Движка нет: держать текст незачем, иначе он всплывёт
                    // неожиданно позже, поверх другого ответа.
                    pendingSpeech = null
                }
            }
        }

        createdEngine = if (isGoogleTtsInstalled()) {
            TextToSpeech(context.applicationContext, onInit, GOOGLE_TTS_PACKAGE)
        } else {
            TextToSpeech(context.applicationContext, onInit)
        }
        tts = createdEngine
    }

    private fun setupUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                // Колбэки TTS приходят на Binder-потоке: синхронизируемся на Main
                // и отбрасываем события устаревших фраз.
                mainHandler.post {
                    if (isDestroyed || utteranceId == null || utteranceId !in activeSessionChunkIds) return@post
                    _isSpeaking.value = true
                    _activeUtteranceId.value = activeSessionLogicalId
                }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    if (isDestroyed || utteranceId == null || utteranceId !in activeSessionChunkIds) return@post
                    if (utteranceId == activeSessionLastChunkId) {
                        val callback = onSpeechDoneCallback
                        clearActiveSpeechState()
                        callback?.invoke()
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    if (isDestroyed || utteranceId == null || utteranceId !in activeSessionChunkIds) return@post
                    clearActiveSpeechState()
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post {
                    if (isDestroyed || utteranceId == null || utteranceId !in activeSessionChunkIds) return@post
                    Log.w(TAG, "ошибка синтеза речи: code=$errorCode")
                    clearActiveSpeechState()
                }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                mainHandler.post {
                    if (isDestroyed || utteranceId == null || utteranceId !in activeSessionChunkIds) return@post
                    clearActiveSpeechState()
                }
            }
        })
    }

    private fun clearActiveSpeechState() {
        _isSpeaking.value = false
        _activeUtteranceId.value = null
        activeSessionLogicalId = null
        activeSessionChunkIds = emptySet()
        activeSessionLastChunkId = null
        onSpeechDoneCallback = null
    }

    fun speak(text: String, utteranceId: String, onDone: () -> Unit = {}) {
        mainHandler.post {
            if (isDestroyed) return@post
            if (!isTtsReady || tts == null) {
                // Движок ещё поднимается: запоминаем фразу и произнесём её
                // сразу после OnInit. Выбрасывать нельзя — это первый ответ.
                pendingSpeech = PendingSpeech(text, utteranceId, onDone)
                initTts()
                return@post
            }
            speakInternal(text, utteranceId, onDone)
        }
    }

    private fun speakInternal(text: String, utteranceId: String, onDone: () -> Unit) {
        val engine = tts ?: return
        // stopSpeakingInternal сбрасывает onSpeechDoneCallback, поэтому порядок
        // важен: сначала останавливаем прошлую фразу, потом ставим новый колбэк.
        stopSpeakingInternal()
        if (currentVoiceName.isBlank()) {
            applyTtsParameters()
        }

        val clean = cleanTextForSpeech(text)
        if (clean.isBlank()) return

        // TextToSpeech.speak отклоняет строки длиннее getMaxSpeechInputLength() (~4000),
        // возвращая ERROR без вызова UtteranceProgressListener — без разбивки на куски
        // _isSpeaking навсегда залипал в true.
        val maxLen = try {
            TextToSpeech.getMaxSpeechInputLength().coerceIn(500, DEFAULT_TTS_CHUNK_LIMIT)
        } catch (_: Exception) {
            DEFAULT_TTS_CHUNK_LIMIT
        }
        val chunks = splitTextForTts(clean, maxLen)
        if (chunks.isEmpty()) return

        val chunkIds = chunks.indices.map { idx ->
            if (chunks.size == 1) utteranceId else "$utteranceId#chunk$idx"
        }

        onSpeechDoneCallback = onDone
        activeSessionLogicalId = utteranceId
        activeSessionChunkIds = chunkIds.toSet()
        activeSessionLastChunkId = chunkIds.last()
        _activeUtteranceId.value = utteranceId
        _isSpeaking.value = true

        val queuedIds = mutableSetOf<String>()
        var lastQueuedId: String? = null
        for (i in chunks.indices) {
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val cid = chunkIds[i]
            val result = try {
                engine.speak(chunks[i], mode, null, cid)
            } catch (e: Exception) {
                Log.w(TAG, "исключение в TextToSpeech.speak", e)
                TextToSpeech.ERROR
            }
            if (result == TextToSpeech.ERROR) {
                Log.w(TAG, "TextToSpeech.speak вернул ERROR на фрагменте $i/${chunks.size}")
                break
            }
            queuedIds += cid
            lastQueuedId = cid
        }

        if (lastQueuedId == null) {
            clearActiveSpeechState()
        } else {
            activeSessionChunkIds = queuedIds
            activeSessionLastChunkId = lastQueuedId
        }
    }

    /** Произносит фразу, отложенную до готовности движка. */
    private fun flushPendingSpeech() {
        val pending = pendingSpeech ?: return
        pendingSpeech = null
        speakInternal(pending.text, pending.utteranceId, pending.onDone)
    }

    /**
     * Воспроизводит тестовую фразу для предпросмотра выбранного голоса и параметров.
     */
    fun previewVoice(
        text: String = tr("Привет! Это проверка голоса в Runner.", "Hi! This is a Runner voice check.")
    ) {
        speak(text, "preview_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        mainHandler.post {
            stopSpeakingInternal()
        }
    }

    private fun stopSpeakingInternal() {
        try {
            tts?.stop()
        } catch (_: Exception) {}
        clearActiveSpeechState()
    }

    fun destroy() {
        isDestroyed = true
        mainHandler.post {
            stopListeningInternal()
            stopSpeakingInternal()
            pendingSpeech = null
            try {
                tts?.shutdown()
            } catch (_: Exception) {}
            tts = null
            isTtsReady = false
            isTtsInitializing = false
        }
    }

    companion object {
        const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"

        /** Метка для logcat: без неё молчаливые отказы движка не найти. */
        const val TAG = "RunnerVoice"

        private const val DEFAULT_TTS_CHUNK_LIMIT = 3_800
        private const val MAX_IDLE_SILENCE_MS = 5 * 60_000L
        private const val MAX_TRANSIENT_RETRIES = 4

        private val TERMINAL_PUNCT = setOf('.', '!', '?', '…', ':', ';')
        private val SPACE_BEFORE_PUNCT = Regex("""\s+([.,!?;:…])""")
        private val MULTI_SPACES = Regex("""\s+""")
        private val AFTER_SENTENCE_END = Regex("""([.!?…]\s+)([\p{Ll}])""")
        // Осторожные правила запятой перед однозначными русскими союзами в середине фразы
        // (применяются только если системный STT не расставил встроенную пунктуацию).
        private val SAFE_CLAUSE_CONJUNCTIONS = Regex(
            """(?<=[\p{L}\d])\s+(потому что|так как|поскольку|чтобы|однако|хотя|но|а не|а также|то есть|например)(?=\s+[\p{L}\d])""",
            RegexOption.IGNORE_CASE
        )
        private val QUESTION_STARTERS = listOf(
            "можно ли", "есть ли", "будет ли", "стоит ли", "нужно ли", "надо ли", "правда ли",
            "как ", "почему ", "зачем ", "сколько ", "когда ", "где ", "куда ", "откуда ",
            "кто ", "что ", "какой ", "какая ", "какое ", "какие ", "чей ", "чья ", "чьи ",
            "можешь ", "умеешь ", "знаешь ", "помнишь ", "подскажешь ",
            "what ", "how ", "why ", "when ", "where ", "who ", "which ",
            "can you ", "could you ", "would you ", "will you ", "is there ",
            "are there ", "do you ", "does ", "did you ", "are you ", "is it "
        )
        private val QUESTION_LI_PATTERN = Regex("""\b[\p{L}]{2,}\s+ли\b""", RegexOption.IGNORE_CASE)

        /** Определяет, является ли распознанная фраза вопросом. */
        internal fun looksLikeQuestion(text: String): Boolean {
            val lower = text.trim().lowercase(Locale.ROOT)
            if (lower.isEmpty()) return false
            if (lower.endsWith("?")) return true
            if (QUESTION_STARTERS.any { lower.startsWith(it) }) return true
            return QUESTION_LI_PATTERN.containsMatchIn(lower)
        }

        /**
         * Локальное форматирование распознанной фразы без сторонних API:
         * нормализация пробелов, заглавные буквы, аккуратные запятые перед однозначными союзами
         * (если движок не поставил их сам) и завершающий знак препинания (`.` или `?`).
         */
        internal fun formatVoiceUtterance(raw: String, finalize: Boolean): String {
            var text = raw.trim()
                .replace(MULTI_SPACES, " ")
                .replace(SPACE_BEFORE_PUNCT, "$1")
            if (text.isEmpty()) return ""

            // Если в тексте нет встроенной пунктуации от Android 13+, добавляем безопасные запятые.
            val hasInternalPunct = text.any { it == ',' || it == ';' || it == ':' || it == '—' }
            if (!hasInternalPunct && text.length >= 16) {
                text = SAFE_CLAUSE_CONJUNCTIONS.replace(text) { m -> ", ${m.groupValues[1]}" }
            }

            // Заглавная первая буква и буквы после конца предложения.
            text = capitalizeFirstLetter(text)
            text = AFTER_SENTENCE_END.replace(text) { m ->
                m.groupValues[1] + m.groupValues[2].uppercase(AppLocale.activeLocale())
            }

            if (finalize && text.last() !in TERMINAL_PUNCT) {
                val wordCount = text.split(' ').count { it.isNotBlank() }
                text = when {
                    looksLikeQuestion(text) -> "$text?"
                    wordCount >= 3 || text.contains(',') -> "$text."
                    else -> text
                }
            }
            return text
        }

        /**
         * Склеивает исходный черновик, накопленные после пауз сегменты диктовки и активный partial
         * в цельный читаемый текст с дедупликацией повторов и расстановкой границ предложений.
         */
        internal fun mergeVoiceTranscript(
            initialPrefix: String,
            committedSegments: List<String>,
            activePartial: String = "",
            finalize: Boolean = false
        ): String {
            val deduped = mutableListOf<String>()
            for (raw in committedSegments) {
                val clean = raw.trim().replace(MULTI_SPACES, " ")
                if (clean.isEmpty()) continue
                val prevNorm = deduped.lastOrNull()?.let(::normalizeForDedup)
                val curNorm = normalizeForDedup(clean)
                if (prevNorm != null && curNorm == prevNorm) continue
                deduped.add(clean)
            }

            val partialClean = activePartial.trim().replace(MULTI_SPACES, " ")
            val includePartial = partialClean.isNotEmpty() &&
                    normalizeForDedup(partialClean) != deduped.lastOrNull()?.let(::normalizeForDedup)

            val parts = mutableListOf<String>()
            val prefixClean = initialPrefix.trim()
            if (prefixClean.isNotEmpty()) {
                parts.add(prefixClean)
            }

            deduped.forEachIndexed { index, seg ->
                val hasMoreAfter = index < deduped.lastIndex || includePartial
                val shouldEndSentence = finalize || hasMoreAfter
                val formatted = formatVoiceUtterance(seg, finalize = shouldEndSentence)
                val ready = if (hasMoreAfter && formatted.isNotEmpty() && formatted.last() !in TERMINAL_PUNCT) {
                    if (looksLikeQuestion(formatted)) "$formatted?" else "$formatted."
                } else {
                    formatted
                }
                if (ready.isNotEmpty()) parts.add(ready)
            }

            if (includePartial) {
                val needCap = parts.isEmpty() || parts.last().lastOrNull() in TERMINAL_PUNCT
                val formattedPartial = if (needCap) {
                    formatVoiceUtterance(partialClean, finalize = false)
                } else {
                    partialClean.replace(SPACE_BEFORE_PUNCT, "$1")
                }
                if (formattedPartial.isNotEmpty()) parts.add(formattedPartial)
            }

            return parts.joinToString(" ").trim()
        }

        /**
         * Определяет, имеет ли смысл отправлять распознанный текст на опциональную
         * постобработку пунктуации текущей моделью.
         */
        internal fun shouldPolishVoiceTranscript(
            text: String,
            polishEnabled: Boolean,
            hasProvider: Boolean
        ): Boolean {
            if (!polishEnabled || !hasProvider) return false
            val trimmed = text.trim()
            if (trimmed.length < 18) return false
            val words = trimmed.split(MULTI_SPACES).count { it.isNotBlank() }
            return words >= 3
        }

        /**
         * Валидирует и очищает ответ модели после полировки диктовки:
         * снимает случайные кавычки/markdown-обёртки и отбрасывает ответы,
         * если модель вместо расстановки пунктуации начала отвечать на вопрос.
         */
        internal fun sanitizePolishedVoiceReply(original: String, reply: String): String? {
            val orig = original.trim()
            if (orig.isEmpty()) return null

            var cleaned = reply.trim()
            if (cleaned.isEmpty()) return null

            // Снимаем случайный тройной бэктик, если модель обернула текст.
            if (cleaned.startsWith("```") && cleaned.endsWith("```") && cleaned.length > 6) {
                cleaned = cleaned.removePrefix("```")
                    .substringAfter('\n', cleaned.removePrefix("```"))
                    .removeSuffix("```")
                    .trim()
            }
            // Снимаем парные внешние кавычки, если их не было в исходнике.
            val quotePairs = listOf('"' to '"', '«' to '»')
            for ((open, close) in quotePairs) {
                if (cleaned.length >= 2 &&
                    cleaned.first() == open &&
                    cleaned.last() == close &&
                    !orig.startsWith(open)
                ) {
                    cleaned = cleaned.substring(1, cleaned.length - 1).trim()
                }
            }
            if (cleaned.isEmpty()) return null

            // Защита от галлюцинаций / ответа вместо корректуры:
            // длина текста не должна сильно расходиться с исходным.
            val maxAllowedLen = (orig.length * 1.45).toInt() + 24
            val minAllowedLen = (orig.length * 0.60).toInt()
            if (cleaned.length > maxAllowedLen || cleaned.length < minAllowedLen) {
                return null
            }
            return cleaned
        }

        private fun normalizeForDedup(text: String): String =
            text.lowercase(Locale.ROOT)
                .replace(Regex("""[^\p{L}\p{N}\s]"""), "")
                .replace(MULTI_SPACES, " ")
                .trim()

        private fun capitalizeFirstLetter(text: String): String {
            val idx = text.indexOfFirst { it.isLetter() }
            if (idx < 0) return text
            val ch = text[idx]
            if (!ch.isLowerCase()) return text
            return text.substring(0, idx) + ch.titlecaseChar() + text.substring(idx + 1)
        }

        /**
         * Разбивает длинный текст на фрагменты не длиннее [maxChunkLength],
         * стараясь резать по границе предложения или слова.
         */
        internal fun splitTextForTts(
            text: String,
            maxChunkLength: Int = DEFAULT_TTS_CHUNK_LIMIT
        ): List<String> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return emptyList()
            val limit = maxChunkLength.coerceAtLeast(1)
            if (trimmed.length <= limit) return listOf(trimmed)

            val chunks = mutableListOf<String>()
            var start = 0
            while (start < trimmed.length) {
                while (start < trimmed.length && trimmed[start].isWhitespace()) start++
                if (start >= trimmed.length) break
                val remaining = trimmed.length - start
                if (remaining <= limit) {
                    chunks += trimmed.substring(start).trim()
                    break
                }
                val hardEnd = start + limit
                val minPreferred = start + (limit / 2)
                var splitAt = -1
                // 1. Сначала граница предложения (. ! ?)
                for (i in hardEnd - 1 downTo minPreferred) {
                    val ch = trimmed[i]
                    if (ch == '.' || ch == '!' || ch == '?' || ch == '…') {
                        splitAt = i + 1
                        break
                    }
                }
                // 2. Затем запятая/точка с запятой/пробел
                if (splitAt == -1) {
                    for (i in hardEnd - 1 downTo minPreferred) {
                        val ch = trimmed[i]
                        if (ch == ';' || ch == ',' || ch == ':') {
                            splitAt = i + 1
                            break
                        }
                    }
                }
                if (splitAt == -1) {
                    for (i in hardEnd - 1 downTo start + 1) {
                        if (trimmed[i].isWhitespace()) {
                            splitAt = i
                            break
                        }
                    }
                }
                if (splitAt <= start) {
                    splitAt = hardEnd
                }
                val piece = trimmed.substring(start, splitAt).trim()
                if (piece.isNotEmpty()) chunks += piece
                start = splitAt
            }
            return chunks
        }

        /**
         * Очищает текст от Markdown-разметки, блоков кода и LaTeX формул,
         * чтобы синтезатор речи не читал служебные символы.
         */
        fun cleanTextForSpeech(raw: String): String {
            return raw
                // Блоки кода заменяем на короткую реплику
                .replace(Regex("""```[\s\S]*?```"""), tr(" Блок кода. ", " Code block. "))
                // Формулы LaTeX в блоках и строках
                .replace(Regex("""\$\$[\s\S]*?\$\$"""), tr(" Математическая формула. ", " Math formula. "))
                .replace(Regex("""\$[^\$\n]+\$"""), tr(" Формула. ", " Formula. "))
                // Ссылки: [текст](ссылка) -> текст
                .replace(Regex("""\[([^\]]+)\]\([^)]+\)"""), "$1")
                // Инлайн-код `code` -> code
                .replace(Regex("""`([^`]+)`"""), "$1")
                // Заголовки, жирный, курсив, зачеркнутый
                .replace(Regex("""[#*_~>`]+"""), "")
                // Лишние пробелы и пустые строки
                .replace(Regex("""\n+"""), ". ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }
    }
}
