package app.duo.home.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.core.util.CrashReporter

/** Показывает отчёт о прошлом сбое (если был) один раз при запуске. */
@Composable
fun CrashReportDialog() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashReporter.pending(context)) }
    val text = report ?: return
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = { CrashReporter.clear(context); report = null },
        title = { Text("Ой, в прошлый раз Duo упал") },
        text = {
            Column {
                Text(
                    "Скопируйте отчёт и отправьте разработчику — так ошибку починят быстрее.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Скопировать") }
        },
        dismissButton = {
            TextButton(onClick = { CrashReporter.clear(context); report = null }) { Text("Закрыть") }
        },
    )
}
