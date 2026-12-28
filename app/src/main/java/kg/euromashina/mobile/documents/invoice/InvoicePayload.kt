package kg.euromashina.mobile.documents.invoice

import java.time.LocalDateTime
import kg.euromashina.mobile.catalogs.EMPTY_REF
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.money
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderLine
import org.json.JSONArray
import org.json.JSONObject

const val INVOICE_ENTITY = "Document_СчетНаОплатуПокупателю"

/** Kept in the comment of the invoice: by it the app finds its document in 1C and does not create a second one. */
fun invoiceMarker(order: WorkOrder) = "EMID-${order.id}"

fun validateForSending(order: WorkOrder) {
    order.validate()
    LocalDateTime.parse(order.date)
    require(ODataClient.GUID.matches(order.id)) { "Некорректный идентификатор заказ-наряда" }
    require(order.contract != null && ODataClient.GUID.matches(order.contract.id)) { "Не определён договор контрагента" }
    require(order.serialNumber.isNotBlank() && order.repairDescription.isNotBlank()) { "Заполните серийный номер и описание ремонта" }
    val accounting = order.accounting
    requireReference(order.customer.id, "контрагент")
    requireReference(accounting.organization, "организация")
    requireReference(accounting.currency, "валюта KGS")
    requireReference(accounting.bank, "банковский счёт")
    if (order.lines.isNotEmpty()) requireReference(accounting.warehouse, "склад")
    require(order.contract.attribute("Организация_Key").equals(accounting.organization, ignoreCase = true)) {
        "Организация должна соответствовать договору"
    }
    (order.lines + order.services).forEach { line ->
        requireReference(line.item.id, "номенклатура")
        require(line.quantity.scale() <= 3 && line.price.scale() <= 2) {
            "Количество: до 3 знаков, цена: до 2 знаков после запятой"
        }
    }
}

private fun requireReference(id: String, label: String) {
    require(ODataClient.GUID.matches(id) && id != EMPTY_REF) { "Выберите: $label" }
}

fun invoicePayload(order: WorkOrder): JSONObject {
    validateForSending(order)
    return buildInvoicePayload(order)
}

internal fun buildInvoicePayload(order: WorkOrder, serialNumberLabel: String = "Серийный номер"): JSONObject {
    val accounting = order.accounting
    return JSONObject()
        .put("Date", order.closedAt.ifBlank { order.date })
        .put("Posted", false)
        .put("Организация_Key", accounting.organization)
        .put("Склад_Key", accounting.warehouse.ifBlank { EMPTY_REF })
        .put("Контрагент_Key", order.customer.id)
        .put("ДоговорКонтрагента_Key", order.contract?.id ?: EMPTY_REF)
        .put("БанковскийСчет_Key", accounting.bank)
        .put("ВалютаДокумента_Key", accounting.currency)
        .put("Курс", 1)
        .put("Кратность", 1)
        .put("СтавкаНДС_Key", EMPTY_REF)
        .put("СтавкаНСП_Key", EMPTY_REF)
        .put("СтавкаНСПУслуги_Key", EMPTY_REF)
        .put("БезналичныйРасчет", accounting.cashless)
        .put("СуммаВключаетНалоги", false)
        .put("МестоПоставки", "КР")
        .put("ВыводитьДоговорВПФ", true)
        .put("ВыводитьКомментарийВПФ", true)
        .put("ТочностьЦены", 2)
        .put("Комментарий", invoiceComment(order, serialNumberLabel))
        .put("СуммаДокумента", order.subtotal)
        .put("Товары", rows(order.lines) { })
        .put("Услуги", rows(order.services) { put("ДополнительныеСведения", serviceDetails(order, it)) })
}

private fun invoiceComment(order: WorkOrder, serialNumberLabel: String): String =
    listOf(invoiceMarker(order), "$serialNumberLabel: ${order.serialNumber}", order.repairDescription, order.comment)
        .filter { it.isNotBlank() }
        .joinToString("\n")

private fun rows(lines: List<WorkOrderLine>, addDetails: JSONObject.(WorkOrderLine) -> Unit) = JSONArray().apply {
    lines.forEachIndexed { index, line -> put(row(index + 1, line).apply { addDetails(line) }) }
}

private fun row(number: Int, line: WorkOrderLine) = JSONObject()
    .put("LineNumber", number)
    .put("Номенклатура_Key", line.item.id)
    .put("Количество", line.quantity)
    .put("Цена", line.price)
    .put("Сумма", line.total)
    .put("СуммаНДС", 0)
    .put("СуммаНСП", 0)
    .put("Всего", line.total)
    .put("СтавкаНСП_Key", EMPTY_REF)
    .put("ПроцентСкидкиНаценки", 0)
    .put("СуммаСкидки", 0)

private fun serviceDetails(order: WorkOrder, line: WorkOrderLine): String {
    val work = line.workDescription.ifBlank { line.item.name }
    val hours = if (line.hourly) "${line.quantity.toPlainString()} ч × ${line.price.money()} KGS/ч" else ""
    return listOf(order.serialNumber, work, hours).filter { it.isNotBlank() }.joinToString("; ")
}
