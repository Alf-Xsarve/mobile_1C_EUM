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

fun invoiceMarker(invoice: WorkOrder) = "EMID-${invoice.id}"

fun validateForSending(invoice: WorkOrder) {
    invoice.validate()
    java.time.LocalDateTime.parse(invoice.date)
    require(ODataClient.GUID.matches(invoice.id)) { "Некорректный идентификатор заказ-наряда" }
    require(invoice.contract != null && ODataClient.GUID.matches(invoice.contract.id)) { "Не определён договор контрагента" }
    require(invoice.vehiclePlate.isNotBlank() && invoice.repairDescription.isNotBlank()) { "Заполните госномер и описание ремонта" }
    val a = invoice.accounting
    fun ref(value: String, label: String) { require(ODataClient.GUID.matches(value) && value != EMPTY_REF) { "Выберите: $label" } }
    ref(invoice.customer.id,"контрагент"); ref(a.organization,"организация"); ref(a.currency,"валюта KGS"); ref(a.bank,"банковский счёт")
    if (invoice.lines.isNotEmpty()) ref(a.warehouse,"склад")
    require(invoice.contract.attribute("Организация_Key").equals(a.organization,true)) { "Организация должна соответствовать договору" }
    (invoice.lines + invoice.services).forEach { line ->
        ref(line.item.id,"номенклатура")
        require(line.quantity.scale() <= 3 && line.price.scale() <= 2) { "Количество: до 3 знаков, цена: до 2 знаков после запятой" }
    }
}

fun invoicePayload(invoice: WorkOrder): JSONObject {
    validateForSending(invoice)
    return buildInvoicePayload(invoice)
}

internal fun buildInvoicePayload(invoice: WorkOrder): JSONObject {
    val a = invoice.accounting
    fun rows(lines: List<WorkOrderLine>, service: Boolean) = JSONArray().apply {
        lines.forEachIndexed { index, line ->
            put(JSONObject().put("LineNumber",index+1).put("Номенклатура_Key",line.item.id).put("Количество",line.quantity).put("Цена",line.price)
                .put("Сумма",line.total).put("СуммаНДС",0).put("СуммаНСП",0).put("Всего",line.total)
                .put("СтавкаНСП_Key",EMPTY_REF).put("ПроцентСкидкиНаценки",0).put("СуммаСкидки",0).apply {
                    if (service) put("ДополнительныеСведения",listOf(invoice.vehiclePlate,line.workDescription.ifBlank { line.item.name },
                        if (line.hourly) "${line.quantity.toPlainString()} ч × ${line.price.money()} KGS/ч" else "").filter { it.isNotBlank() }.joinToString("; "))
                })
        }
    }
    return JSONObject().put("Date",invoice.closedAt.ifBlank { invoice.date }).put("Posted",false).put("Организация_Key",a.organization).put("Склад_Key",a.warehouse.ifBlank { EMPTY_REF })
        .put("Контрагент_Key",invoice.customer.id).put("ДоговорКонтрагента_Key",invoice.contract?.id ?: EMPTY_REF).put("БанковскийСчет_Key",a.bank)
        .put("ВалютаДокумента_Key",a.currency).put("Курс",1).put("Кратность",1).put("СтавкаНДС_Key",EMPTY_REF)
        .put("СтавкаНСП_Key",EMPTY_REF).put("СтавкаНСПУслуги_Key",EMPTY_REF)
        .put("БезналичныйРасчет",a.cashless).put("СуммаВключаетНалоги",false).put("МестоПоставки","КР")
        .put("ВыводитьДоговорВПФ",true).put("ВыводитьКомментарийВПФ",true).put("ТочностьЦены",2)
        .put("Комментарий",listOf(invoiceMarker(invoice),"Госномер: ${invoice.vehiclePlate}",invoice.repairDescription,invoice.comment).filter { it.isNotBlank() }.joinToString("\n"))
        .put("СуммаДокумента",invoice.subtotal).put("Товары",rows(invoice.lines,false)).put("Услуги",rows(invoice.services,true))
}
