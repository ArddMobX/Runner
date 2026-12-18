package com.runner.app.service

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.runner.app.util.VoiceManager

/**
 * Системная служба распознавания речи Android.
 * Обязательный компонент для квалификации приложения в роли системного ассистента (RoleManager.ROLE_ASSISTANT).
 *
 * Когда Runner выбран системным ассистентом, ОС может направлять запросы распознавания
 * речи из самого Runner и сторонних приложений сюда. Вместо пустой заглушки (которая
 * подвешивала микрофон по всему устройству) служба делегирует распознавание внешнему
 * системному распознавателю, а если его нет — сразу возвращает ошибку через Callback.
 */
class RunnerRecognitionService : RecognitionService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeRecognizers = LinkedHashMap<Callback, SpeechRecognizer>()

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        if (listener == null) return
        mainHandler.post {
            cleanupRecognizer(listener)
            val externalComponent = VoiceManager.findExternalRecognitionComponent(this)
            if (externalComponent == null) {
                runCatching { listener.error(SpeechRecognizer.ERROR_CLIENT) }
                return@post
            }
            try {
                val delegate = SpeechRecognizer.createSpeechRecognizer(this, externalComponent)
                delegate.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        runCatching { listener.readyForSpeech(params ?: Bundle()) }
                    }

                    override fun onBeginningOfSpeech() {
                        runCatching { listener.beginningOfSpeech() }
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        runCatching { listener.rmsChanged(rmsdB) }
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {
                        if (buffer != null) {
                            runCatching { listener.bufferReceived(buffer) }
                        }
                    }

                    override fun onEndOfSpeech() {
                        runCatching { listener.endOfSpeech() }
                    }

                    override fun onError(error: Int) {
                        cleanupRecognizer(listener)
                        runCatching { listener.error(error) }
                    }

                    override fun onResults(results: Bundle?) {
                        cleanupRecognizer(listener)
                        runCatching { listener.results(results ?: Bundle()) }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        runCatching { listener.partialResults(partialResults ?: Bundle()) }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                activeRecognizers[listener] = delegate
                delegate.startListening(recognizerIntent ?: Intent())
            } catch (_: Exception) {
                cleanupRecognizer(listener)
                runCatching { listener.error(SpeechRecognizer.ERROR_CLIENT) }
            }
        }
    }

    override fun onCancel(listener: Callback?) {
        if (listener == null) return
        mainHandler.post {
            val recognizer = activeRecognizers.remove(listener)
            try {
                recognizer?.cancel()
                recognizer?.destroy()
            } catch (_: Exception) {}
        }
    }

    override fun onStopListening(listener: Callback?) {
        if (listener == null) return
        mainHandler.post {
            try {
                activeRecognizers[listener]?.stopListening()
            } catch (_: Exception) {
                cleanupRecognizer(listener)
            }
        }
    }

    override fun onDestroy() {
        mainHandler.post {
            activeRecognizers.values.forEach { recognizer ->
                try {
                    recognizer.cancel()
                    recognizer.destroy()
                } catch (_: Exception) {}
            }
            activeRecognizers.clear()
        }
        super.onDestroy()
    }

    private fun cleanupRecognizer(listener: Callback) {
        val existing = activeRecognizers.remove(listener)
        try {
            existing?.destroy()
        } catch (_: Exception) {}
    }
}
