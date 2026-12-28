package kg.euromashina.mobile.informationregisters.prices

import java.math.BigDecimal
import org.json.JSONObject

const val PRICES_ENTITY = "InformationRegister_ЦеныНоменклатуры"

data class PriceQuote(val item: String, val organization: String, val priceType: String, val period: String,
    val sourceCurrency: String, val documentCurrency: String, val sourcePrice: BigDecimal, val price: BigDecimal,
    val rate: BigDecimal = BigDecimal.ONE, val multiplicity: BigDecimal = BigDecimal.ONE, val asOfDate: String = period.take(10)) {
    fun json() = JSONObject().put("item",item).put("organization",organization).put("priceType",priceType).put("period",period)
        .put("sourceCurrency",sourceCurrency).put("documentCurrency",documentCurrency).put("sourcePrice",sourcePrice.toPlainString())
        .put("price",price.toPlainString()).put("rate",rate.toPlainString()).put("multiplicity",multiplicity.toPlainString()).put("asOfDate",asOfDate)
    companion object { fun fromJson(j: JSONObject) = PriceQuote(j.getString("item"),j.getString("organization"),j.getString("priceType"),j.getString("period"),
        j.getString("sourceCurrency"),j.getString("documentCurrency"),j.getString("sourcePrice").toBigDecimal(),j.getString("price").toBigDecimal(),
        j.optString("rate","1").toBigDecimal(),j.optString("multiplicity","1").toBigDecimal(),j.optString("asOfDate",j.getString("period").take(10))) }
}
