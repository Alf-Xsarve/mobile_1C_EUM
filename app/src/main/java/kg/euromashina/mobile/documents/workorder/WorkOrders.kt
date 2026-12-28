package kg.euromashina.mobile.documents.workorder

import kg.euromashina.mobile.catalogs.references
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.isSignInRejected
import kg.euromashina.mobile.common.exchange.readableError
import kg.euromashina.mobile.documents.invoice.InvoicePdfs
import kg.euromashina.mobile.documents.invoice.InvoiceSender
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Saving a work order on the phone and closing it with an invoice in 1C. */
class WorkOrders(private val session: AppSession, private val invoicePdfs: InvoicePdfs) {
    fun save(invoice: WorkOrder, onSaved: () -> Unit) = session.perform {
        val database = session.database()
        val old = withContext(Dispatchers.IO) { database.workOrders().firstOrNull { it.id == invoice.id } }
        check(old == null || old.status in setOf(WorkOrderStatus.DRAFT,WorkOrderStatus.ERROR)) { "Закрытый или неподтверждённый заказ-наряд нельзя изменить" }
        invoice.validate()
        withContext(Dispatchers.IO) { database.save(invoice.copy(status = WorkOrderStatus.DRAFT, message = "", exchangePayload = "")) }
        session.reload(); onSaved()
    }

    /** Closes the work order: creates the invoice in 1C and downloads its print form. Also re-checks an unconfirmed one. */
    fun close(id: String) = session.perform {
        check(!session.mutable.value.demoMode) { "В учебном режиме заказ-наряд нельзя закрыть: счёт создаётся в 1С" }
        val active = session.client()
        val database = session.database()
        val order = checkNotNull(withContext(Dispatchers.IO) { database.workOrders().firstOrNull { it.id == id } }) { "Заказ-наряд не найден" }
        check(order.status != WorkOrderStatus.SENT) { "Заказ-наряд уже закрыт" }
        val fields = session.mutable.value.invoiceFields
        fun store(invoice: WorkOrder) {
            database.save(invoice)
            session.mutable.update { state -> if (session.client === active) state.copy(workOrders = state.workOrders.map { if (it.id == invoice.id) invoice else it }) else state }
        }
        val result = withContext(Dispatchers.IO) {
            val ready = if (order.status in setOf(WorkOrderStatus.SENDING, WorkOrderStatus.UNCERTAIN)) order else try {
                val currency = database.references()["Catalog_Валюты"].orEmpty().firstOrNull { it.code == "417" }?.id
                completeWorkOrder(active, order, fields, checkNotNull(currency) { "Из 1С не загружена валюта «сом» (код 417). Обновите справочники на вкладке «Загрузка»" })
            } catch (error: Exception) {
                if (error !is CancellationException) store(order.copy(status = WorkOrderStatus.ERROR, message = readableError(error)))
                throw error
            }
            val sent = InvoiceSender(active, ::store).send(ready)
            // A rejected order keeps only what the user entered, so corrected 1C defaults apply next time.
            if (sent.status == WorkOrderStatus.ERROR) order.copy(status = sent.status, message = sent.message).also(::store) else sent
        }
        session.reload()
        if (result.status != WorkOrderStatus.SENT) error(result.message)
        try { invoicePdfs.show(result, refresh = true) }
        catch (error: Exception) {
            if (error is CancellationException || isSignInRejected(error)) throw error
            session.mutable.update { it.copy(message = "Заказ-наряд закрыт, создан счёт № ${result.remoteNumber}. PDF получить не удалось: ${readableError(error)}. Попробуйте ещё раз из карточки заказ-наряда.") }
        }
    }
}
