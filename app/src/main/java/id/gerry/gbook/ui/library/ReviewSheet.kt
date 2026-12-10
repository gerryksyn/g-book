package id.gerry.gbook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import id.gerry.gbook.Book
import id.gerry.gbook.ui.HapticStyle
import id.gerry.gbook.ui.rememberHapticAction
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.theme.GBookBottomSheet
import id.gerry.gbook.ui.theme.GBookColors

/**
 * Full-width AMOLED sheet for rating and reviewing a finished book.
 *
 * The v1.1.9 version was an AlertDialog with a paragraph of explanation, a narrow star row and
 * three stacked buttons. It was cramped, and the button stack grew taller than the useful content.
 * This sheet keeps every field full width, gives the stars and the readout fixed heights so they
 * cannot shake while dragging, and puts Share, Skip and Cancel in one balanced action row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReviewSheet(
    book: Book,
    onDismiss: () -> Unit,
    onShare: (String?, Float?) -> Unit
) {
    var reviewText by remember { mutableStateOf(book.review.orEmpty()) }
    var rating by remember { mutableStateOf(book.rating) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    GBookBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 12.dp)
        ) {
            Text(
                text = "Rate & review",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = normaliseDetailText(book.title).ifBlank { "Untitled" },
                style = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineBreak = LineBreak.Paragraph
                ),
                softWrap = true
            )

            Spacer(Modifier.height(18.dp))
            RatingBar(rating = rating, onChange = { rating = it })

            Spacer(Modifier.height(16.dp))
            TextField(
                value = reviewText,
                onValueChange = { reviewText = it },
                placeholder = { Text("Write your review", softWrap = true) },
                textStyle = MaterialTheme.typography.bodyLarge,
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = GBookColors.SurfaceHigh,
                    unfocusedContainerColor = GBookColors.SurfaceMid,
                    focusedIndicatorColor = GBookColors.Accent,
                    unfocusedIndicatorColor = GBookColors.OutlineSoft,
                    cursorColor = GBookColors.Accent
                ),
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                maxLines = 8
            )

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = rememberHapticAction(HapticStyle.Medium) {
                    onShare(reviewText.takeIf { it.isNotBlank() }, rating)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Share", maxLines = 1, softWrap = false)
            }
            // Two columns, not three: at the app's type scale a three-item row squeezed
            // "Cancel" into "Canc / el". Each label now has half the sheet to itself.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = rememberLightHapticAction { onShare(null, rating) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Skip", maxLines = 1, softWrap = false)
                }
                TextButton(
                    onClick = rememberLightHapticAction(onDismiss),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
