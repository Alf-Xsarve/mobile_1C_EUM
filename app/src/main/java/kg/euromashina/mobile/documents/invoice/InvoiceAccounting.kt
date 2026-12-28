package kg.euromashina.mobile.documents.invoice

import org.json.JSONObject

data class InvoiceAccounting(
    val organization: String = "", val warehouse: String = "", val bank: String = "", val currency: String = "",
    val priceType: String = "", val vat: String = "", val goodsTax: String = "", val serviceTax: String = "",
    val vatPercent: String = "", val goodsPercent: String = "", val servicePercent: String = "",
    val pricesIncludeTax: Boolean = false, val cashless: Boolean = true,
) {
    fun json() = JSONObject().put("organization", organization).put("warehouse", warehouse).put("bank", bank).put("currency", currency)
        .put("priceType", priceType).put("vat", vat).put("goodsTax", goodsTax).put("serviceTax", serviceTax)
        .put("vatPercent", vatPercent).put("goodsPercent", goodsPercent).put("servicePercent", servicePercent)
        .put("pricesIncludeTax", pricesIncludeTax).put("cashless", cashless)
    companion object { fun fromJson(j: JSONObject) = InvoiceAccounting(j.optString("organization"), j.optString("warehouse"), j.optString("bank"), j.optString("currency"),
        j.optString("priceType"), j.optString("vat"), j.optString("goodsTax"), j.optString("serviceTax"), j.optString("vatPercent"), j.optString("goodsPercent"), j.optString("servicePercent"), j.optBoolean("pricesIncludeTax"), j.optBoolean("cashless", true)) }
}
