package kg.euromashina.mobile.documents.invoice

import java.math.BigDecimal
import java.math.RoundingMode
import kg.euromashina.mobile.catalogs.EMPTY_REF
import kg.euromashina.mobile.common.parseDecimal
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderLine
import org.json.JSONArray

private val HUNDRED = BigDecimal(100)

/**
 * Freeze the old wire representation only when reading an already attempted 0.7 document.
 * New drafts and all new POSTs never use the legacy tax calculation.
 */
internal fun legacyPayloadForMigration(order: WorkOrder): String {
    val accounting = order.accounting
    // The comment is compared with the invoice in 1C, where version 0.7 wrote this label.
    val payload = buildInvoicePayload(order, serialNumberLabel = "Госномер")
    val goods = addTaxes(payload.getJSONArray("Товары"), order.lines, accounting, accounting.goodsPercent, accounting.goodsTax)
    val services =
        addTaxes(payload.getJSONArray("Услуги"), order.services, accounting, accounting.servicePercent, accounting.serviceTax)
    return payload
        .put("СтавкаНДС_Key", accounting.vat)
        .put("СтавкаНСП_Key", accounting.goodsTax.ifBlank { EMPTY_REF })
        .put("СтавкаНСПУслуги_Key", accounting.serviceTax.ifBlank { EMPTY_REF })
        .put("СуммаВключаетНалоги", accounting.pricesIncludeTax)
        .put("СуммаДокумента", goods + services)
        .toString()
}

/** Writes VAT and sales tax into the rows and returns their total. */
private fun addTaxes(
    rows: JSONArray,
    lines: List<WorkOrderLine>,
    accounting: InvoiceAccounting,
    salesPercent: String,
    salesTax: String,
): BigDecimal {
    val vatRate = parseDecimal(accounting.vatPercent) ?: BigDecimal.ZERO
    val salesRate = parseDecimal(salesPercent) ?: BigDecimal.ZERO
    val divisor = if (accounting.pricesIncludeTax) HUNDRED + vatRate + salesRate else HUNDRED
    var total = BigDecimal.ZERO
    lines.forEachIndexed { index, line ->
        val vat = line.total.multiply(vatRate).divide(divisor, 2, RoundingMode.HALF_UP)
        val sales = line.total.multiply(salesRate).divide(divisor, 2, RoundingMode.HALF_UP)
        val amount = if (accounting.pricesIncludeTax) line.total else line.total + vat + sales
        rows.getJSONObject(index)
            .put("СуммаНДС", vat)
            .put("СуммаНСП", sales)
            .put("Всего", amount)
            .put("СтавкаНСП_Key", salesTax)
        total += amount
    }
    return total
}
