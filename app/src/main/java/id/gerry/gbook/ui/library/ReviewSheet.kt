package id.gerry.gbook.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import id.gerry.gbook.Book
import id.gerry.gbook.ui.HapticStyle
import id.gerry.gbook.ui.rememberHapticAction
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.share.AndroidTextMeasurer
import id.gerry.gbook.ui.share.StoryCardKind
import id.gerry.gbook.ui.share.planForBody
import id.gerry.gbook.ui.share.reviewFooterAction
import id.gerry.gbook.ui.share.ReviewFooterAction
import id.gerry.gbook.ui.theme.GBookBottomSheet
import id.gerry.gbook.ui.theme.GBookColors

/**
 * Full-width AMOLED sheet for rating and reviewing a finished book.
 *
 * v1.3.7 removed the old three-button stack. Cancel is now the standard top-right close icon,
 * and the footer has exactly two actions: a full-width Share pill and one centred, quieter action
 * underneath. That action says "Save & close" when there is something to keep and "Skip for now"
 * when the sheet is empty, so the two outcomes are no longer ambiguous side by side.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReviewSheet(
    book: Book,
    onDismiss: () -> Unit,
    onSave: (String?, Float?) -> Unit,
    onShare: (String?, Float?) -> Unit
) {
    var reviewText by remember { mutableStateOf(book.review.orEmpty()) }
    var rating by remember { mutableStateOf(book.rating) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val footer = reviewFooterAction(rating != null, reviewText.isNotBlank())
    val fitLabel = remember(reviewText, rating, book.title, book.author) {
        if (reviewText.isBlank()) {
            ""
        } else {
            // The exact Paint-backed planner the exporter uses: same title/author header height,
            // same measured line wraps, same card count.
            planForBody(
                kind = StoryCardKind.Finished,
                text = reviewText,
                rated = rating != null,
                title = book.title,
                author = book.author,
                measurer = AndroidTextMeasurer
            ).statusLabel
        }
    }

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
            // Header row: all the identity on the left, one unmistakable close control on the right.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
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
                }
                IconButton(
                    onClick = rememberLightHapticAction(onDismiss),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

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
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                minLines = 4,
                maxLines = 8
            )
            // Live, transparent feedback: the same planner the exporter uses decides whether the
            // review fits one story card or needs more, so the label cannot promise a fit the PNG
            // will not deliver.
            if (fitLabel.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = fitLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    softWrap = true
                )
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = rememberHapticAction(HapticStyle.Medium) {
                    onShare(reviewText.takeIf { it.isNotBlank() }, rating)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) {
                Text("Share", maxLines = 1, softWrap = false)
            }

            // One quiet action, centred under Share. No split Skip / Cancel pair above the
            // gesture bar: the reader gets one clear way out that keeps whatever they entered.
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(
                    onClick = rememberLightHapticAction {
                        if (footer == ReviewFooterAction.SaveAndClose) {
                            onSave(reviewText.takeIf { it.isNotBlank() }, rating)
                        } else {
                            onSave(null, null)
                        }
                    }
                ) {
                    Text(
                        text = if (footer == ReviewFooterAction.SaveAndClose) "Save & close" else "Skip for now",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
