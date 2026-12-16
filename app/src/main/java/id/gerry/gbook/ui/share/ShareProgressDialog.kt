package id.gerry.gbook.ui.share

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.gerry.gbook.Book
import id.gerry.gbook.ui.rememberLightHapticAction
import id.gerry.gbook.ui.theme.GBookDialog
import kotlinx.coroutines.launch

/**
 * Dialog that previews the generated social-media share card for one book. The graphic is
 * rendered by the same story renderer as the export, scaled down; tapping "Share…" renders the
 * pixel-exact 1080x1920 PNG (cover + progress + app icon), exposes it through a
 * [androidx.core.content.FileProvider] Uri, and hands it to the target social app via an image
 * ACTION_SEND intent (WhatsApp / Instagram when installed, system share sheet otherwise).
 */
@Composable
internal fun ShareProgressDialog(context: Context, book: Book, onDismiss: () -> Unit) {
    // The activity already holds the latest book; a fresh store read here could race with
    // SharedPreferences.apply() and show an older percentage than the library tile that was tapped.
    val source = book
    val scope = rememberCoroutineScope()
    GBookDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Share your progress",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "A ready-to-post card for ${source.title}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                ShareProgressCard(source)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tapping Share generates a 1080×1920 story card (cover + progress + G-Book) and sends it straight to Instagram or WhatsApp.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = rememberLightHapticAction {
                    // Keep the dialog (and its composition scope) alive while the card renders
                    // off the main thread, then dismiss as the share sheet opens.
                    scope.launch {
                        shareProgress(context, source)
                        onDismiss()
                    }
                }
            ) { Text("Share…", color = MaterialTheme.colorScheme.primary) }
        },
        dismissButton = {
            TextButton(onClick = rememberLightHapticAction(onDismiss)) {
                Text("Done", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
