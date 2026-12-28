package kg.euromashina.mobile.documents.invoice

import java.io.File
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

private const val SAVE_FAILED = "Не удалось сохранить PDF на телефоне"

/** Print forms of the invoices: downloaded from 1C and kept on the phone. */
class InvoicePdfs(private val session: AppSession) {
    /** Opens the saved print form, or downloads it when there is none or a fresh copy is requested. */
    fun open(id: String, refresh: Boolean = false) = session.perform {
        val order = session.mutable.value.workOrders.firstOrNull { it.id == id && it.status == WorkOrderStatus.SENT }
        show(checkNotNull(order) { "Сначала закройте заказ-наряд" }, refresh)
    }

    fun close() {
        session.mutable.update { it.copy(invoicePdf = null) }
    }

    suspend fun show(order: WorkOrder, refresh: Boolean) {
        val active = session.client()
        val file = withContext(Dispatchers.IO) {
            val account = active.identity.databaseName.removeSuffix(".db")
            val folder = File(session.application.filesDir, "invoices/$account/${order.id}")
            val copies = folder.listFiles { file -> file.extension == "pdf" }.orEmpty()
            val saved = copies.maxByOrNull { it.lastModified() }
            if (saved != null && !refresh) return@withContext saved
            val downloaded = download(active, order, folder)
            copies.filter { it != downloaded }.forEach { it.delete() }
            downloaded
        }
        session.updateFor(active) { it.copy(invoicePdf = InvoicePdf(order.id, order.remoteNumber, file)) }
    }

    private fun download(active: ODataClient, order: WorkOrder, folder: File): File {
        val bytes = active.invoicePdf(order.remoteId)
        check(folder.isDirectory || folder.mkdirs()) { SAVE_FAILED }
        val number = order.remoteNumber.replace(Regex("[^\\p{L}\\p{N}-]"), "_").ifBlank { order.id.take(8) }
        // A new name for every copy: the preview must not keep showing a replaced file.
        val target = File(folder, "Счет_${number}_${System.currentTimeMillis()}.pdf")
        // Written under another name first, so that a half-written file is never taken for a saved copy.
        val part = File(folder, "download.part").apply { writeBytes(bytes) }
        check(part.renameTo(target)) { SAVE_FAILED }
        return target
    }
}
