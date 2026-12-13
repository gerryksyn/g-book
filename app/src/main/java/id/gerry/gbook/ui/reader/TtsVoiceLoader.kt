package id.gerry.gbook.ui.reader

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Loads the system TTS voice list away from Compose click handlers.
 *
 * A vendor engine that never called its init listener used to leave the settings dropdown in a
 * permanent loading state, and constructing TextToSpeech on a plain IO thread could fail because
 * that thread has no Looper. Each load now owns a private HandlerThread and is bounded by a
 * timeout; cancellation and timeout both shut the temporary engine down.
 */
internal object TtsVoiceLoader {
    suspend fun load(context: Context): List<Voice> = withContext(Dispatchers.IO) {
        val thread = HandlerThread("gbook-tts-voices", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
        val handler = Handler(thread.looper)
        val engineRef = AtomicReference<TextToSpeech?>(null)
        try {
            withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                suspendCancellableCoroutine<List<Voice>> { cont ->
                    var resumed = false
                    fun finish(voices: List<Voice>) {
                        if (resumed) return
                        resumed = true
                        if (cont.isActive) cont.resume(voices)
                    }
                    handler.post {
                        runCatching {
                            engineRef.set(
                                TextToSpeech(context.applicationContext) { status ->
                                    handler.post {
                                        val voices = if (status == TextToSpeech.SUCCESS) {
                                            runCatching {
                                                engineRef.get()?.voices
                                                    ?.filter { it.isLocalGBookVoice() }
                                                    ?.sortedWith(
                                                        compareBy<Voice> { it.locale?.language.orEmpty() }
                                                            .thenBy { it.locale?.country.orEmpty() }
                                                            .thenBy { it.name }
                                                    )
                                                    ?: emptyList()
                                            }.getOrDefault(emptyList())
                                        } else emptyList()
                                        finish(voices)
                                    }
                                }
                            )
                        }.onFailure { finish(emptyList()) }
                    }
                    cont.invokeOnCancellation {
                        handler.post {
                            runCatching { engineRef.get()?.shutdown() }
                            thread.quitSafely()
                        }
                    }
                }
            } ?: emptyList()
        } finally {
            handler.post {
                runCatching { engineRef.get()?.shutdown() }
                thread.quitSafely()
            }
        }
    }

    private const val LOAD_TIMEOUT_MS = 5_000L
}

private fun Voice.isLocalGBookVoice(): Boolean {
    if (isNetworkConnectionRequired) return false
    val locale = locale ?: return false
    val language = locale.language.lowercase(Locale.ROOT)
    val country = locale.country.uppercase(Locale.ROOT)
    return (language == "en" && (country == "US" || country == "GB")) ||
        language == "id" || language == "in"
}
