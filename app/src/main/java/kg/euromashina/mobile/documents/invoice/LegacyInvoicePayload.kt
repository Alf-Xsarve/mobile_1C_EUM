package kg.euromashina.mobile.documents.invoice

import java.math.BigDecimal
import java.math.RoundingMode
import kg.euromashina.mobile.catalogs.EMPTY_REF
import kg.euromashina.mobile.common.parseDecimal
import kg.euromashina.mobile.documents.workorder.WorkOrder

/** Freeze the old wire representation only when reading an already attempted 0.7 document.
 * New drafts and all new POSTs never use the legacy tax calculation. */
internal fun legacyPayloadForMigration(invoice: WorkOrder): String {
    val payload = buildInvoicePayload(invoice)
    val a = invoice.accounting
    var total = BigDecimal.ZERO
    listOf("Товары" to invoice.lines,"Услуги" to invoice.services).forEach { (section,lines) ->
        lines.forEachIndexed { index,line ->
            val vatRate = parseDecimal(a.vatPercent) ?: BigDecimal.ZERO
            val salesRate = parseDecimal(if(section == "Услуги") a.servicePercent else a.goodsPercent) ?: BigDecimal.ZERO
            val divisor = if(a.pricesIncludeTax) BigDecimal(100)+vatRate+salesRate else BigDecimal(100)
            val vat = line.total.multiply(vatRate).divide(divisor,2,java.math.RoundingMode.HALF_UP)
            val sales = line.total.multiply(salesRate).divide(divisor,2,java.math.RoundingMode.HALF_UP)
            val amount = if(a.pricesIncludeTax) line.total else line.total+vat+sales
            payload.getJSONArray(section).getJSONObject(index).put("СуммаНДС",vat).put("СуммаНСП",sales).put("Всего",amount)
                .put("СтавкаНСП_Key",if(section == "Услуги") a.serviceTax else a.goodsTax)
            total += amount
        }
    }
    return payload.put("СтавкаНДС_Key",a.vat).put("СтавкаНСП_Key",a.goodsTax.ifBlank { EMPTY_REF })
        .put("СтавкаНСПУслуги_Key",a.serviceTax.ifBlank { EMPTY_REF }).put("СуммаВключаетНалоги",a.pricesIncludeTax)
        .put("СуммаДокумента",total).toString()
}
