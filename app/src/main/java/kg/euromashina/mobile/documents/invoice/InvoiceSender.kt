package kg.euromashina.mobile.documents.invoice

import java.math.BigDecimal
import kg.euromashina.mobile.catalogs.BANK_ACCOUNTS_ENTITY
import kg.euromashina.mobile.catalogs.CURRENCIES_ENTITY
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.KGS_CODE
import kg.euromashina.mobile.catalogs.ORGANIZATIONS_ENTITY
import kg.euromashina.mobile.catalogs.WAREHOUSES_ENTITY
import kg.euromashina.mobile.catalogs.contracts.CONTRACTS_ENTITY
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataException
import kg.euromashina.mobile.common.exchange.ODataSchema
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderStatus
import org.json.JSONArray
import org.json.JSONObject

/** Answers by which 1C refuses a request instead of failing in the middle of it. */
private val REFUSALS = setOf(400, 401, 403, 404, 405, 415, 422)

private val REQUIRED_FIELDS = listOf(
    "Организация_Key", "Контрагент_Key", "ДоговорКонтрагента_Key", "БанковскийСчет_Key", "ВалютаДокумента_Key",
    "Товары", "Услуги", "Комментарий",
)

private val COMPARED_FIELDS = listOf(
    "Организация_Key", "Склад_Key", "Контрагент_Key", "ДоговорКонтрагента_Key", "БанковскийСчет_Key", "ВалютаДокумента_Key",
    "СтавкаНДС_Key", "СтавкаНСП_Key", "СтавкаНСПУслуги_Key", "МестоПоставки", "Комментарий",
)

private val COMPARED_AMOUNTS = listOf("Количество", "Цена", "Сумма", "СуммаНДС", "СуммаНСП", "Всего", "СуммаСкидки")

/** A persisted SENDING state is never automatically POSTed again. */
class InvoiceSender(private val client: ODataClient, private val save: (WorkOrder) -> Unit) {
    fun send(order: WorkOrder): WorkOrder {
        if (order.status == WorkOrderStatus.SENT) return order
        var posted = false
        var created = false
        var current = order
        return try {
            // An unconfirmed invoice is compared with what was really sent, not with a newly built request.
            val payload =
                if (order.status.unconfirmed && order.exchangePayload.isNotBlank()) JSONObject(order.exchangePayload)
                else invoicePayload(order)
            current = order.copy(exchangePayload = payload.toString())
            val existing = client.findInvoice(invoiceMarker(order))
            when {
                existing.isNotEmpty() -> confirm(
                    current, existing, payload,
                    success = "Подтверждено в 1С",
                    failure = "Найден документ с отличающимися данными или несколько документов. Проверьте 1С",
                )
                order.status.unconfirmed ->
                    finish(current, WorkOrderStatus.UNCERTAIN, "Документ пока не найден. Повторное создание заблокировано до проверки в 1С")
                else -> {
                    checkReferences(order)
                    finish(current, WorkOrderStatus.SENDING, "Отправка в 1С")
                    posted = true
                    client.createInvoice(payload)
                    created = true
                    confirm(
                        current, client.findInvoice(invoiceMarker(order)), payload,
                        success = "Непроведённый счёт создан в 1С",
                        failure = "Ответ получен, но состав счёта ещё не подтверждён. Выполните сверку",
                    )
                }
            }
        } catch (error: Exception) {
            val refused = !created && error is ODataException && error.status in REFUSALS
            val replyLost = posted && !refused
            val status = if (order.status.unconfirmed || replyLost) WorkOrderStatus.UNCERTAIN else WorkOrderStatus.ERROR
            val message =
                if (replyLost) "Связь прервалась или ответ неоднозначен. Нужна сверка с 1С"
                else error.message ?: "Ошибка отправки"
            val failed = finish(current, status, message)
            if (error is ODataException && error.status == 401) throw error
            failed
        }
    }

    private fun confirm(order: WorkOrder, found: List<JSONObject>, payload: JSONObject, success: String, failure: String): WorkOrder {
        val invoice = found.singleOrNull()?.takeIf { matches(it, payload) }
            ?: return finish(order, WorkOrderStatus.UNCERTAIN, failure)
        val confirmed = order.copy(remoteId = invoice.optString("Ref_Key"), remoteNumber = invoice.optString("Number"))
        return finish(confirmed, WorkOrderStatus.SENT, success)
    }

    private fun finish(order: WorkOrder, status: WorkOrderStatus, message: String): WorkOrder =
        order.copy(status = status, message = message).also(save)

    /** Catalogs on the phone may be out of date, so everything the invoice refers to is checked in 1C before sending. */
    private fun checkReferences(order: WorkOrder) {
        val schema = client.metadata()
        val accounting = order.accounting
        require(schema.fields[INVOICE_ENTITY].orEmpty().containsAll(REQUIRED_FIELDS)) { "Счёт не полностью опубликован в OData" }
        val contract = record(CONTRACTS_ENTITY, order.contract!!.id, schema)
        require(contract.refersTo("Owner_Key", order.customer.id) && contract.refersTo("Организация_Key", accounting.organization)) {
            "Договор или его настройки в 1С изменились"
        }
        record(ORGANIZATIONS_ENTITY, accounting.organization, schema)
        record(CatalogKind.CUSTOMERS.entity, order.customer.id, schema)
        val currency = record(CURRENCIES_ENTITY, accounting.currency, schema)
        require(currency.optString("Code") == KGS_CODE) { "Валюта документа должна быть KGS (417)" }
        val bank = record(BANK_ACCOUNTS_ENTITY, accounting.bank, schema)
        val ownBank = bank.refersTo("Owner", accounting.organization) && bank.optString("Owner_Type").endsWith(ORGANIZATIONS_ENTITY)
        require(ownBank && !bank.optBoolean("ВАрхиве")) { "Банковский счёт должен принадлежать организации" }
        if (order.lines.isNotEmpty()) {
            val warehouse = record(WAREHOUSES_ENTITY, accounting.warehouse, schema)
            require(!warehouse.optBoolean("IsFolder")) { "Выберите склад, а не папку" }
        }
        (order.lines + order.services).map { it.item }.distinctBy { it.id }.forEach { item ->
            val product = record(CatalogKind.PRODUCTS.entity, item.id, schema)
            require(!product.optBoolean("IsFolder") && product.optBoolean("Услуга") == item.isService) {
                "Изменился вид номенклатуры ${item.name}"
            }
        }
    }

    private fun record(entity: String, id: String, schema: ODataSchema): JSONObject {
        val record = client.record(entity, id, schema)
        require(!record.optBoolean("DeletionMark")) { "Объект помечен на удаление: $entity" }
        return record
    }

    private fun JSONObject.refersTo(field: String, id: String): Boolean = optString(field).equals(id, ignoreCase = true)

    companion object {
        /** True when the invoice in 1C has the same content as the request of the app. A missing field is a difference. */
        fun matches(remote: JSONObject, expected: JSONObject): Boolean = runCatching {
            ODataClient.GUID.matches(remote.getString("Ref_Key")) && !remote.optBoolean("DeletionMark") &&
                COMPARED_FIELDS.all { remote.getString(it) == expected.getString(it) } &&
                remote.getBoolean("СуммаВключаетНалоги") == expected.getBoolean("СуммаВключаетНалоги") &&
                sameAmount(remote, expected, "СуммаДокумента") &&
                sameRows(remote.getJSONArray("Товары"), expected.getJSONArray("Товары"), ::sameGoods) &&
                sameRows(remote.getJSONArray("Услуги"), expected.getJSONArray("Услуги"), ::sameService)
        }.getOrDefault(false)

        private fun sameRows(remote: JSONArray, expected: JSONArray, same: (JSONObject, JSONObject) -> Boolean): Boolean =
            remote.length() == expected.length() &&
                (0 until expected.length()).all { same(remote.getJSONObject(it), expected.getJSONObject(it)) }

        private fun sameGoods(remote: JSONObject, expected: JSONObject): Boolean =
            listOf("Номенклатура_Key", "СтавкаНСП_Key").all { remote.getString(it) == expected.getString(it) } &&
                COMPARED_AMOUNTS.all { sameAmount(remote, expected, it) }

        private fun sameService(remote: JSONObject, expected: JSONObject): Boolean = sameGoods(remote, expected) &&
            remote.optString("ДополнительныеСведения") == expected.optString("ДополнительныеСведения")

        /** By value: 1C may return 100 as 100.00. */
        private fun sameAmount(remote: JSONObject, expected: JSONObject, field: String): Boolean =
            amount(remote, field).compareTo(amount(expected, field)) == 0

        private fun amount(json: JSONObject, field: String): BigDecimal = json.get(field).toString().toBigDecimal()
    }
}
