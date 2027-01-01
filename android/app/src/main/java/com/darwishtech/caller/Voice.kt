package com.darwishtech.caller

import android.media.AudioAttributes
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice as SystemVoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Says who is calling, with the phone's own speech engine. Use from the main thread only. */
class Voice(private val app: CallerApp) {
    private val audio = app.getSystemService(AudioManager::class.java)
    private var speaking: Job? = null

    /** Follows the phone's silent and vibrate modes, and stops as soon as the ringing does. */
    fun announce(name: String) {
        if (!app.store.rules.announce || audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        speaking?.cancel()
        speaking = app.scope.launch {
            val engine = open(name) ?: return@launch
            try {
                repeat(RING_WAIT_SECONDS * 4) { if (!ringing()) delay(250) }
                repeat(TIMES) {
                    if (!ringing()) return@launch
                    speak(engine, name)
                    repeat(GAP_SECONDS * 4) { if (ringing()) delay(250) }
                }
            } finally {
                engine.shutdown()
            }
        }
    }

    /** False when the phone has no voice for the name's language. */
    suspend fun tryOut(name: String): Boolean {
        val engine = open(name) ?: return false
        try {
            speak(engine, name)
            delay(GAP_SECONDS * 1000L)
        } finally {
            engine.shutdown()
        }
        return true
    }

    private fun ringing() = audio.mode == AudioManager.MODE_RINGTONE

    private fun speak(engine: TextToSpeech, name: String) = engine.speak(if (isArabic(name)) "$name بيتصل" else "$name is calling", TextToSpeech.QUEUE_FLUSH, null, "caller")

    private suspend fun open(name: String): TextToSpeech? {
        val ready = CompletableDeferred<Boolean>()
        val engine = TextToSpeech(app) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
        val voice = if (withTimeoutOrNull(5_000) { ready.await() } == true) pick(engine.voices.orEmpty(), if (isArabic(name)) "ar" else "en") else null
        if (voice == null) {
            engine.shutdown()
            return null
        }
        engine.voice = voice
        engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        return engine
    }

    companion object {
        private const val TIMES = 3
        private const val GAP_SECONDS = 4
        private const val RING_WAIT_SECONDS = 8

        fun isArabic(text: String) = text.any { it in '\u0600'..'\u06FF' }

        /** Only voices that work on the phone itself, so the caller's name is not sent anywhere. */
        fun pick(voices: Collection<SystemVoice>, language: String): SystemVoice? = voices
            .filter { it.locale.language == language && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
            .maxByOrNull { it.quality }
    }
}
