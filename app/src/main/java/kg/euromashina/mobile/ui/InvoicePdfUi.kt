package kg.euromashina.mobile.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kg.euromashina.mobile.InvoicePdf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private const val PAGE_WIDTH = 1400
private const val MAX_PREVIEW_PAGES = 20

private fun renderPages(file: File): List<Bitmap> = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
    PdfRenderer(descriptor).use { renderer ->
        (0 until minOf(renderer.pageCount, MAX_PREVIEW_PAGES)).map { index ->
            renderer.openPage(index).use { page ->
                Bitmap.createBitmap(PAGE_WIDTH, (PAGE_WIDTH.toLong() * page.height / page.width).toInt().coerceIn(1, 4000), Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(android.graphics.Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoicePdfDialog(pdf: InvoicePdf, busy: Boolean, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    var error by remember(pdf.file) { mutableStateOf<String?>(null) }
    val pages by produceState<List<Bitmap>?>(null, pdf.file) {
        value = null
        value = try { withContext(Dispatchers.IO) { renderPages(pdf.file) } } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) {
            error = "Не удалось показать PDF. Нажмите «Обновить» или откройте файл в другом приложении."
            emptyList()
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("invoice-pdf")) {
            Column(Modifier.safeDrawingPadding().fillMaxSize()) {
                TopAppBar(title = { Text("Счёт № ${pdf.number}", fontSize = 16.sp) }, expandedHeight = 48.dp,
                    actions = { TextButton(onClick = onDismiss) { Text("Закрыть") } })
                if (pages == null || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().background(Color(0xFFE6E6E6)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pages.orEmpty()) { page -> Image(page.asImageBitmap(), "Страница счёта", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                }
                Button(onClick = { activity?.let { printPdf(it, pdf) } }, enabled = !busy && activity != null, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("invoice-print")) { Text("Печать") }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { activity?.let { if (!sendPdf(it, pdf.file)) error = "На телефоне нет приложения для отправки PDF" } }, enabled = !busy) { Text("Отправить") }
                    TextButton(onClick = onRefresh, enabled = !busy) { Text("Обновить из 1С") }
                }
            }
        }
    }
}

private fun sendPdf(activity: Activity, file: File): Boolean {
    val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Chooser previews and older targets read the permission from the clip data.
    send.clipData = android.content.ClipData.newRawUri(file.name, uri)
    return try { activity.startActivity(Intent.createChooser(send, "Отправить счёт")); true } catch (_: ActivityNotFoundException) { false }
}

private fun printPdf(activity: Activity, pdf: InvoicePdf) {
    val manager = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
    manager.print("Счёт ${pdf.number}", PdfPrintAdapter(pdf.file), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
}

/** Hands the file received from 1C to the Android print service unchanged. */
internal class PdfPrintAdapter(private val file: File) : PrintDocumentAdapter() {
    override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancellation: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
        if (cancellation?.isCanceled == true) { callback.onLayoutCancelled(); return }
        callback.onLayoutFinished(PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build(), old != new)
    }

    override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancellation: CancellationSignal?, callback: WriteResultCallback) {
        try {
            FileInputStream(file).use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
            if (cancellation?.isCanceled == true) callback.onWriteCancelled() else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (error: Exception) { callback.onWriteFailed(error.message) }
    }
}
