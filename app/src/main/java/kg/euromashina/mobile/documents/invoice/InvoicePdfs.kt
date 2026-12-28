package kg.euromashina.mobile.documents.invoice

import java.io.File
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Print forms of the invoices: downloaded from 1C and kept on the phone. */
class InvoicePdfs(private val session: AppSession) {
    /** Opens the saved print form, or downloads it when there is none or a fresh copy is requested. */
    fun open(id: String, refresh: Boolean = false) = session.perform {
        show(checkNotNull(session.mutable.value.workOrders.firstOrNull { it.id == id && it.status == WorkOrderStatus.SENT }) { "Сначала закройте заказ-наряд" }, refresh)
    }

    fun close() { session.mutable.update { it.copy(invoicePdf = null) } }

    suspend fun show(invoice: WorkOrder, refresh: Boolean) {
        val active = session.client()
        val file = withContext(Dispatchers.IO) {
            val folder = File(session.application.filesDir, "invoices/${active.identity.databaseName.removeSuffix(".db")}/${invoice.id}")
            // A new name for every copy: the preview must not keep showing a replaced file.
            val copies = folder.listFiles { entry -> entry.extension == "pdf" }.orEmpty()
            val saved = copies.maxByOrNull { it.lastModified() }
            if (saved != null && !refresh) saved else {
                val bytes = active.invoicePdf(invoice.remoteId)
                check(folder.isDirectory || folder.mkdirs()) { "Не удалось сохранить PDF на телефоне" }
                val number = invoice.remoteNumber.replace(Regex("[^\\p{L}\\p{N}-]"), "_").ifBlank { invoice.id.take(8) }
                val part = File(folder, "download.part").apply { writeBytes(bytes) }
                val target = File(folder, "Счет_${number}_${System.currentTimeMillis()}.pdf")
                check(part.renameTo(target)) { "Не удалось сохранить PDF на телефоне" }
                copies.filter { it != target }.forEach { it.delete() }
                target
            }
        }
        session.mutable.update { state -> if (session.client === active) state.copy(invoicePdf = InvoicePdf(invoice.id, invoice.remoteNumber, file)) else state }
    }
}
