package kg.euromashina.mobile.documents.invoice

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kg.euromashina.mobile.R
import kg.euromashina.mobile.common.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PAGE_WIDTH = 1400
private const val MAX_PAGE_HEIGHT = 4000
private const val MAX_PREVIEW_PAGES = 20

private fun renderPages(file: File): List<Bitmap> =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            (0 until minOf(renderer.pageCount, MAX_PREVIEW_PAGES)).map { index -> renderer.openPage(index).use(::renderPage) }
        }
    }

private fun renderPage(page: PdfRenderer.Page): Bitmap {
    val height = (PAGE_WIDTH.toLong() * page.height / page.width).toInt().coerceIn(1, MAX_PAGE_HEIGHT)
    val bitmap = Bitmap.createBitmap(PAGE_WIDTH, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.WHITE)
    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    return bitmap
}

@Composable
fun InvoicePdfDialog(pdf: InvoicePdf, busy: Boolean, onRefresh: () -> Unit, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    var error by remember(pdf.file) { mutableStateOf<String?>(null) }
    val pages by produceState<List<Bitmap>?>(null, pdf.file) {
        value = null
        value = try {
            withContext(Dispatchers.IO) { renderPages(pdf.file) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "Не удалось показать PDF. Нажмите «Обновить» или откройте файл в другом приложении."
            emptyList()
        }
    }
    FullScreenDialog("Счёт № ${pdf.number}", onDismiss, Modifier.testTag("invoice-pdf"), actions = {
        TextButton(onClick = onRefresh, enabled = !busy) { Text("Обновить") }
    }) {
        if (pages == null || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { ErrorNote(it, Modifier.padding(Dimens.gap)) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentPadding = PaddingValues(Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.small),
        ) {
            items(pages.orEmpty()) { page ->
                Image(page.asImageBitmap(), "Страница счёта", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            }
        }
        BottomPanel {
            MainButton(
                "Печать",
                { activity?.let { printPdf(it, pdf) } },
                Modifier.fillMaxWidth().testTag("invoice-print"),
                !busy && activity != null,
                R.drawable.ic_print,
            )
            SecondButton(
                "Отправить",
                { if (activity != null && !sendPdf(activity, pdf.file)) error = "На телефоне нет приложения для отправки PDF" },
                Modifier.fillMaxWidth(),
                !busy,
                R.drawable.ic_share,
            )
        }
    }
}

/** False if no app on the phone can take the file. */
private fun sendPdf(activity: Activity, file: File): Boolean {
    val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/pdf")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Chooser previews and older targets read the permission from the clip data.
    send.clipData = ClipData.newRawUri(file.name, uri)
    return try {
        activity.startActivity(Intent.createChooser(send, "Отправить счёт"))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun printPdf(activity: Activity, pdf: InvoicePdf) {
    val manager = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
    val attributes = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()
    manager.print("Счёт ${pdf.number}", PdfPrintAdapter(pdf.file), attributes)
}

/** Hands the file received from 1C to the Android print service unchanged. */
internal class PdfPrintAdapter(private val file: File) : PrintDocumentAdapter() {
    override fun onLayout(
        old: PrintAttributes?,
        new: PrintAttributes?,
        cancellation: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellation?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(file.name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, old != new)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellation: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        try {
            FileInputStream(file).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output -> input.copyTo(output) }
            }
            if (cancellation?.isCanceled == true) callback.onWriteCancelled()
            else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (error: Exception) {
            callback.onWriteFailed(error.message)
        }
    }
}
