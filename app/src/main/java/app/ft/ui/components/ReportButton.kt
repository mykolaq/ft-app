package app.ft.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.ft.core.DiagReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import app.ft.R
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.ft.projection.CarSnapshots
import app.ft.projection.FrameGate

/**
 * Action icon button that generates a diagnostic ZIP archive via [DiagReport], saves a copy
 * to Downloads, and opens the Android share sheet. Shows an inline progress spinner while building.
 */
@Composable
fun ReportButton() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf<FrameGate?>(null) }
    val sendReport: (FrameGate?) -> Unit = { gate ->
        offer = null
        busy = true
        scope.launch {
            val app = context.applicationContext
            val report = withContext(Dispatchers.IO) {
                runCatching {
                    val image = gate?.let { CarSnapshots.capture(it) }
                    try { DiagReport.build(app, image) } finally { image?.recycle() }
                }.getOrNull()
            }
            val uri = report?.let { withContext(Dispatchers.IO) { DiagReport.saveToDownloads(app, it) } }
            busy = false
            if (report == null || uri == null) {
                Toast.makeText(context, context.getString(R.string.report_failed), Toast.LENGTH_LONG).show()
                return@launch
            }
            Toast.makeText(context, context.getString(R.string.report_saved), Toast.LENGTH_LONG).show()
            val send = Intent(Intent.ACTION_SEND)
                .setType("application/zip")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, report.name)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Use FLAG_ACTIVITY_NEW_TASK in case context is not an Activity or chooser launches externally.
            runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.report_send)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
    offer?.let { gate ->
        AlertDialog(
            onDismissRequest = { offer = null },
            title = { Text(stringResource(R.string.shot_attach)) },
            text = { Text(stringResource(R.string.shot_privacy)) },
            confirmButton = {
                TextButton(onClick = { sendReport(null) }) { Text(stringResource(R.string.shot_without)) }
            },
            dismissButton = {
                TextButton(onClick = { sendReport(gate) }) { Text(stringResource(R.string.shot_with)) }
            }
        )
    }
    IconButton(enabled = !busy, onClick = {
        offer = CarSnapshots.source.value
        if (offer == null) sendReport(null)
    }) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        else Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.report_cd))
    }
}
