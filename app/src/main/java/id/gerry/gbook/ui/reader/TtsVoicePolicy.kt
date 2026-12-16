package id.gerry.gbook.ui.reader

/**
 * Pure voice-selection and reconfiguration rules for TTS startup.
 *
 * The device-side engine exposes Android's [android.speech.tts.Voice], whose queries are binder
 * calls. Keeping the *decisions* here means they can be tested without an engine, and the engine
 * only performs a binder call when a value really changed.
 */

internal data class VoiceInfo(
    val name: String,
    val language: String,
    val country: String = "",
    val networkRequired: Boolean = false,
    val installed: Boolean = true
)

internal object TtsVoicePolicy {
    /**
     * A voice can start speaking without a network round trip only when it is installed and does
     * not require a connection. A network voice left as the system default was the source of the
     * 1-3 second silent pause on Play.
     */
    fun isOfflineReady(voice: VoiceInfo): Boolean =
        voice.name.isNotBlank() && voice.installed && !voice.networkRequired

    /**
     * Chooses the voice to apply.
     *
     * An explicit, available user choice always wins — including a network voice they deliberately
     * selected in Settings. Otherwise the system default is used only if it is offline-ready; if
     * it is not, the first installed offline English voice wins, then any offline voice. This keeps
     * the fallback deterministic and never blocks synthesis on the network.
     */
    fun preferred(
        voices: List<VoiceInfo>,
        requestedName: String?,
        defaultName: String?
    ): VoiceInfo? {
        if (voices.isEmpty()) return null
        val requested = requestedName?.takeIf { it.isNotBlank() }?.let { name ->
            voices.firstOrNull { it.name == name }
        }
        if (requested != null) return requested

        val default = defaultName?.takeIf { it.isNotBlank() }?.let { name ->
            voices.firstOrNull { it.name == name }
        }
        if (default != null && isOfflineReady(default)) return default

        return voices.firstOrNull { isOfflineReady(it) && it.language.equals("en", ignoreCase = true) }
            ?: voices.firstOrNull(::isOfflineReady)
    }
}

/** Which engine setters actually need to run for a new desired configuration. */
internal data class TtsConfigPlan(
    val setVoice: Boolean,
    val setRate: Boolean,
    val setPitch: Boolean
) {
    val needsWork: Boolean get() = setVoice || setRate || setPitch
}

/**
 * Tracks the values already pushed to the engine so a repeated settings callback does not reload
 * the voice model or re-issue binder calls ahead of a pending speak().
 */
internal class TtsConfigCache {
    private var voiceName: String? = null
    private var rate = Float.NaN
    private var pitch = Float.NaN

    fun plan(voice: String?, newRate: Float, newPitch: Float): TtsConfigPlan {
        val plan = TtsConfigPlan(
            setVoice = voiceName != voice,
            setRate = rate != newRate,
            setPitch = pitch != newPitch
        )
        voiceName = voice
        rate = newRate
        pitch = newPitch
        return plan
    }

    /** Called after an engine death so the next configuration is applied in full. */
    fun reset() {
        voiceName = null
        rate = Float.NaN
        pitch = Float.NaN
    }
}
