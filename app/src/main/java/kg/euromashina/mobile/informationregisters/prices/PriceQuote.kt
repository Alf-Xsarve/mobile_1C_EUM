package kg.euromashina.mobile.informationregisters.prices

import java.math.BigDecimal
import org.json.JSONObject

const val PRICES_ENTITY = "InformationRegister_ЦеныНоменклатуры"

/** The price from 1C kept by older versions with an order line. It is read and saved unchanged, but not used. */
data class PriceQuote(
    val item: String,
    val organization: String,
    val priceType: String,
    val period: String,
    val sourceCurrency: String,
    val documentCurrency: String,
    val sourcePrice: BigDecimal,
    val price: BigDecimal,
    val rate: BigDecimal = BigDecimal.ONE,
    val multiplicity: BigDecimal = BigDecimal.ONE,
    val asOfDate: String = period.take(10),
) {
    fun json(): JSONObject = JSONObject()
        .put("item", item)
        .put("organization", organization)
        .put("priceType", priceType)
        .put("period", period)
        .put("sourceCurrency", sourceCurrency)
        .put("documentCurrency", documentCurrency)
        .put("sourcePrice", sourcePrice.toPlainString())
        .put("price", price.toPlainString())
        .put("rate", rate.toPlainString())
        .put("multiplicity", multiplicity.toPlainString())
        .put("asOfDate", asOfDate)

    companion object {
        fun fromJson(json: JSONObject) = PriceQuote(
            item = json.getString("item"),
            organization = json.getString("organization"),
            priceType = json.getString("priceType"),
            period = json.getString("period"),
            sourceCurrency = json.getString("sourceCurrency"),
            documentCurrency = json.getString("documentCurrency"),
            sourcePrice = json.getString("sourcePrice").toBigDecimal(),
            price = json.getString("price").toBigDecimal(),
            rate = json.optString("rate", "1").toBigDecimal(),
            multiplicity = json.optString("multiplicity", "1").toBigDecimal(),
            asOfDate = json.optString("asOfDate", json.getString("period").take(10)),
        )
    }
}
