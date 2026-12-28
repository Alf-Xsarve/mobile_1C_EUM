package kg.euromashina.mobile.documents.invoice

import org.json.JSONObject

/** Accounting fields of an invoice. Taxes are only in orders of older versions; the price type is saved, but not used. */
data class InvoiceAccounting(
    val organization: String = "",
    val warehouse: String = "",
    val bank: String = "",
    val currency: String = "",
    val priceType: String = "",
    val vat: String = "",
    val goodsTax: String = "",
    val serviceTax: String = "",
    val vatPercent: String = "",
    val goodsPercent: String = "",
    val servicePercent: String = "",
    val pricesIncludeTax: Boolean = false,
    val cashless: Boolean = true,
) {
    fun json(): JSONObject = JSONObject()
        .put("organization", organization)
        .put("warehouse", warehouse)
        .put("bank", bank)
        .put("currency", currency)
        .put("priceType", priceType)
        .put("vat", vat)
        .put("goodsTax", goodsTax)
        .put("serviceTax", serviceTax)
        .put("vatPercent", vatPercent)
        .put("goodsPercent", goodsPercent)
        .put("servicePercent", servicePercent)
        .put("pricesIncludeTax", pricesIncludeTax)
        .put("cashless", cashless)

    companion object {
        fun fromJson(json: JSONObject) = InvoiceAccounting(
            organization = json.optString("organization"),
            warehouse = json.optString("warehouse"),
            bank = json.optString("bank"),
            currency = json.optString("currency"),
            priceType = json.optString("priceType"),
            vat = json.optString("vat"),
            goodsTax = json.optString("goodsTax"),
            serviceTax = json.optString("serviceTax"),
            vatPercent = json.optString("vatPercent"),
            goodsPercent = json.optString("goodsPercent"),
            servicePercent = json.optString("servicePercent"),
            pricesIncludeTax = json.optBoolean("pricesIncludeTax"),
            cashless = json.optBoolean("cashless", true),
        )
    }
}
