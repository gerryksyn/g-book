package id.gerry.gbook.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView

/**
 * G-Book's haptic vocabulary.
 *
 * Every interactive surface picks a style from this list instead of choosing a raw
 * [HapticFeedbackConstants] value. Keeping the mapping in one place is what makes the feedback
 * feel consistent: the same *kind* of interaction always feels the same, and different kinds of
 * interaction are clearly distinguishable by touch alone. That matters more than usual here —
 * a reader with low vision navigates largely by touch, so the vibration pattern is part of the
 * interface, not decoration.
 *
 * All pulses go through [View.performHapticFeedback], so Android's own "touch feedback" system
 * setting still silences the whole app when the user wants silence.
 */
enum class HapticStyle {
    /** Light tick — navigation tabs, list rows, chips, icon buttons. */
    Light,

    /** Slightly firmer click — toggles, switches, checkboxes, tab headers. */
    Toggle,

    /** Crisp key-like tap — text selection, cursor placement. */
    Selection,

    /** Medium knock — primary actions such as Play, Import, Share. */
    Medium,

    /** Positive confirmation — a task finished successfully. */
    Confirm,

    /** Negative/warning — destructive confirmation, rejected input. */
    Warning,

    /** Very fine tick used repeatedly while a slider is dragged. */
    SliderTick,

    /** Drag/selection handle grabbed or moved. */
    Handle
}

/**
 * Maps a [HapticStyle] onto the best constant this device understands. Newer constants are
 * guarded so the same code runs from API 26 to the current release.
 */
private fun HapticStyle.toConstant(): Int = when (this) {
    HapticStyle.Light -> HapticFeedbackConstants.CLOCK_TICK
    HapticStyle.Toggle -> HapticFeedbackConstants.VIRTUAL_KEY
    HapticStyle.Selection -> HapticFeedbackConstants.KEYBOARD_TAP
    HapticStyle.Medium ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.CONTEXT_CLICK
    HapticStyle.Confirm ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.LONG_PRESS
    HapticStyle.Warning ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
        else HapticFeedbackConstants.LONG_PRESS
    HapticStyle.SliderTick ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) HapticFeedbackConstants.TEXT_HANDLE_MOVE
        else HapticFeedbackConstants.CLOCK_TICK
    HapticStyle.Handle ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.GESTURE_START
        else HapticFeedbackConstants.CONTEXT_CLICK
}

/** Fires one haptic pulse of [style] on this view. */
fun View.performHaptic(style: HapticStyle) {
    performHapticFeedback(style.toConstant())
}

/**
 * A stable `(HapticStyle) -> Unit` for the current composition. Use this when a composable needs
 * to buzz from inside a gesture or animation callback rather than from an onClick lambda.
 */
@Composable
fun rememberHaptics(): (HapticStyle) -> Unit {
    val view = LocalView.current
    return remember(view) { { style -> view.performHaptic(style) } }
}

/**
 * Wraps [action] so it fires one haptic pulse of [style] immediately before running.
 *
 * Apply this to buttons, menu items, toggles, cards and other explicit choices. Do not attach it
 * to passive reader taps, blank space, scrolling containers, or gesture movement — buzzing for
 * things the user did not "press" is what makes haptics feel noisy instead of responsive.
 */
@Composable
fun rememberHapticAction(
    style: HapticStyle = HapticStyle.Light,
    action: () -> Unit
): () -> Unit {
    val view = LocalView.current
    val currentAction = rememberUpdatedState(action)
    return remember(view, style) {
        {
            view.performHaptic(style)
            currentAction.value()
        }
    }
}

/** Variant for callbacks that receive a value, such as switches and menu expansion changes. */
@Composable
fun <T> rememberHapticAction(
    style: HapticStyle = HapticStyle.Light,
    action: (T) -> Unit
): (T) -> Unit {
    val view = LocalView.current
    val currentAction = rememberUpdatedState(action)
    return remember(view, style) {
        { value ->
            view.performHaptic(style)
            currentAction.value(value)
        }
    }
}

/**
 * Backwards-compatible alias for the light confirmation pulse used by most call sites.
 * New code should name its intent with [rememberHapticAction] and an explicit [HapticStyle].
 */
@Composable
fun rememberLightHapticAction(action: () -> Unit): () -> Unit =
    rememberHapticAction(HapticStyle.Light, action)

/** Value-receiving alias of [rememberLightHapticAction]. */
@Composable
fun <T> rememberLightHapticAction(action: (T) -> Unit): (T) -> Unit =
    rememberHapticAction(HapticStyle.Light, action)
