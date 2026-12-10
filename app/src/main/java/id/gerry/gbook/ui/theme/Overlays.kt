package id.gerry.gbook.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The one place modal surfaces are styled.
 *
 * Before v1.1.6 every sheet, dropdown and dialog named its own container colour, or named none at
 * all and inherited Material's tonal-elevation grey. The result was a grey long-press menu on an
 * otherwise true-black app, and a different grey in each dialog. These wrappers exist so a modal
 * cannot be built with a surface that does not belong to the palette: the call site supplies the
 * content and nothing else.
 */

/** Bottom sheets are rounded at the top only, because the bottom meets the screen edge. */
internal val GBookSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Dialogs float clear of the screen on all four sides. */
internal val GBookDialogShape = RoundedCornerShape(28.dp)

/** Dropdowns are smaller than sheets, so their corners are tighter. */
private val MenuShape = RoundedCornerShape(18.dp)

/** Primary text on an overlay surface. Matches `onSurface`, spelled out so overlays never drift. */
private val OverlayText = Color(0xFFF3EDF7)

/** Secondary text on an overlay surface. Matches `onSurfaceVariant`. */
private val OverlaySubText = Color(0xFFD8CCDE)

/**
 * House dialog.
 *
 * `tonalElevation = 0.dp` is the important part: Material 3 raises a dialog by blending the
 * primary colour into its container, which is exactly the washed-out tint that made these dialogs
 * look grey. The AMOLED surface plus a single hairline border gives the same sense of depth
 * without lifting the black.
 */
@Composable
internal fun GBookDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    text: @Composable (() -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.border(1.dp, GBookColors.OverlayOutline, GBookDialogShape),
        shape = GBookDialogShape,
        containerColor = GBookColors.SheetSurface,
        tonalElevation = 0.dp,
        titleContentColor = OverlayText,
        textContentColor = OverlaySubText,
        title = title,
        text = text,
        confirmButton = confirmButton,
        dismissButton = dismissButton
    )
}

/**
 * House bottom sheet: AMOLED shell, no tonal tint, accent-quiet drag handle, hairline border.
 *
 * [ModalBottomSheet] draws its own scrim and handles the drag, so the only thing this wrapper
 * controls is what the sheet looks like once it is up.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GBookBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = GBookSheetShape,
        containerColor = GBookColors.SheetSurface,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.62f),
        dragHandle = { BottomSheetDefaults.DragHandle(color = GBookColors.OutlineSoft) },
        modifier = Modifier.border(1.dp, GBookColors.OverlayOutline, GBookSheetShape),
        content = content
    )
}

/**
 * House dropdown menu.
 *
 * A menu is a small overlay that can land on top of a sheet, so it takes the one step up from
 * [GBookColors.SheetSurface] rather than the same colour. The border does the rest of the work:
 * without it a charcoal menu on a charcoal sheet has no edge at all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GBookDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = MenuShape,
        containerColor = GBookColors.MenuSurface,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, GBookColors.OverlayOutline),
        content = content
    )
}
