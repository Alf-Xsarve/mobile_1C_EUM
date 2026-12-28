package kg.euromashina.mobile.documents.workorder

import kg.euromashina.mobile.catalogs.CURRENCIES_ENTITY
import kg.euromashina.mobile.catalogs.KGS_CODE
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.isSignInRejected
import kg.euromashina.mobile.common.exchange.readableError
import kg.euromashina.mobile.common.storage.LocalStore
import kg.euromashina.mobile.documents.invoice.InvoicePdfs
import kg.euromashina.mobile.documents.invoice.InvoiceSender
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Saving a work order on the phone and closing it with an invoice in 1C. */
class WorkOrders(private val session: AppSession, private val invoicePdfs: InvoicePdfs) {
    fun save(order: WorkOrder, onSaved: () -> Unit) = session.perform {
        val database = session.database()
        val saved = withContext(Dispatchers.IO) { database.workOrders().firstOrNull { it.id == order.id } }
        check(saved == null || saved.status.editable) { "Закрытый или неподтверждённый заказ-наряд нельзя изменить" }
        order.validate()
        withContext(Dispatchers.IO) {
            database.save(order.copy(status = WorkOrderStatus.DRAFT, message = "", exchangePayload = ""))
        }
        session.reload()
        onSaved()
    }

    /** Closes the work order: creates the invoice in 1C and downloads its print form. Also re-checks an unconfirmed one. */
    fun close(id: String) = session.perform {
        check(!session.mutable.value.demoMode) { "В учебном режиме заказ-наряд нельзя закрыть: счёт создаётся в 1С" }
        val active = session.client()
        val database = session.database()
        val order = withContext(Dispatchers.IO) { database.workOrders().firstOrNull { it.id == id } }
        checkNotNull(order) { "Заказ-наряд не найден" }
        check(order.status != WorkOrderStatus.SENT) { "Заказ-наряд уже закрыт" }
        val fields = session.mutable.value.invoiceFields
        val result = withContext(Dispatchers.IO) { createInvoice(active, database, order, fields) }
        session.reload()
        if (result.status != WorkOrderStatus.SENT) error(result.message)
        showPdf(result)
    }

    private fun createInvoice(active: ODataClient, database: LocalStore, order: WorkOrder, fields: InvoiceFields): WorkOrder {
        fun store(changed: WorkOrder) {
            database.save(changed)
            session.updateFor(active) { state ->
                state.copy(workOrders = state.workOrders.map { if (it.id == changed.id) changed else it })
            }
        }

        // The fields of an unconfirmed invoice are already chosen: it is only looked for in 1C.
        val ready = if (order.status.unconfirmed) order else try {
            completeWorkOrder(active, order, fields, currency(database))
        } catch (error: Exception) {
            if (error !is CancellationException) {
                store(order.copy(status = WorkOrderStatus.ERROR, message = readableError(error)))
            }
            throw error
        }
        val sent = InvoiceSender(active, ::store).send(ready)
        if (sent.status != WorkOrderStatus.ERROR) return sent
        // A rejected order keeps only what the user entered, so corrected 1C defaults apply next time.
        return order.copy(status = sent.status, message = sent.message).also(::store)
    }

    private fun currency(database: LocalStore): String {
        val currency = database.references()[CURRENCIES_ENTITY].orEmpty().firstOrNull { it.code == KGS_CODE }
        return checkNotNull(currency) {
            "Из 1С не загружена валюта «сом» (код 417). Обновите справочники на вкладке «Загрузка»"
        }.id
    }

    /** The order is already closed here, so a failed download is only reported. */
    private suspend fun showPdf(order: WorkOrder) {
        try {
            invoicePdfs.show(order, refresh = true)
        } catch (error: Exception) {
            if (error is CancellationException || isSignInRejected(error)) throw error
            val message = "Заказ-наряд закрыт, создан счёт № ${order.remoteNumber}. " +
                "PDF получить не удалось: ${readableError(error)}. Попробуйте ещё раз из карточки заказ-наряда."
            session.mutable.update { it.copy(message = message) }
        }
    }
}
