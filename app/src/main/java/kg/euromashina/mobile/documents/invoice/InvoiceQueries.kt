package kg.euromashina.mobile.documents.invoice

import java.io.IOException
import kg.euromashina.mobile.catalogs.EMPTY_REF
import kg.euromashina.mobile.common.exchange.MobileSettingsException
import kg.euromashina.mobile.common.exchange.ODataClient
import org.json.JSONObject

/** Values resolved by 1C for one customer; the warehouse may be empty. */
data class InvoiceDetails(val contract: String, val organization: String, val bank: String, val warehouse: String)

/** 1C fills in the fields hidden from the user and checks the chosen ones. */
fun ODataClient.invoiceDetails(customer: String, contract: String = "", warehouse: String = "", bank: String = ""): InvoiceDetails {
    val chosen = mapOf("customer" to customer, "contract" to contract, "warehouse" to warehouse, "bank" to bank)
        .filterValues { it.isNotBlank() }
    require(chosen.values.all { ODataClient.GUID.matches(it) } && customer.isNotBlank()) { "Некорректная ссылка в реквизитах счёта" }
    val response = service("invoice-details?" + chosen.entries.joinToString("&") { "${it.key}=${it.value}" })
    if (response.status !in 200..299) throw serviceFailure(response.status, response.body)
    val json = JSONObject(response.body)
    fun id(name: String) = json.getString(name).also {
        require(ODataClient.GUID.matches(it) && it != EMPTY_REF) { "1С вернула некорректную ссылку: $name" }
    }
    return InvoiceDetails(
        contract = id("contract"),
        organization = id("organization"),
        bank = id("bank"),
        warehouse = if (json.optString("warehouse").isBlank()) "" else id("warehouse"),
    )
}

/** The standard 1C print form of the invoice. */
fun ODataClient.invoicePdf(id: String): ByteArray {
    require(ODataClient.GUID.matches(id)) { "Некорректная ссылка на счёт" }
    val response = serviceFile("invoices/$id/pdf")
    if (response.status !in 200..299) throw serviceFailure(response.status, response.body.toString(Charsets.UTF_8))
    check(response.body.size > 4 && String(response.body, 0, 4, Charsets.ISO_8859_1) == "%PDF") { "1С вернула не PDF-файл" }
    return response.body
}

/** Two found invoices are enough to see that the marker is not unique. */
fun ODataClient.findInvoice(marker: String): List<JSONObject> {
    require(Regex("^EMID-[0-9a-fA-F-]{36}$").matches(marker))
    val filter = "substringof('$marker',Комментарий) eq true"
    val found = readRows(INVOICE_ENTITY, mapOf("\$filter" to filter, "\$top" to "2"))
    check(found.all { it.optString("Комментарий").contains(marker) }) { "1С вернула неточное совпадение идентификатора счёта" }
    return found
}

fun ODataClient.createInvoice(payload: JSONObject): JSONObject = create(INVOICE_ENTITY, payload)

private fun serviceFailure(status: Int, body: String): Exception {
    if (status == 401 || status == 403) return MobileSettingsException(status)
    val message = runCatching { JSONObject(body).optString("message") }.getOrDefault("")
    return IOException(message.ifBlank {
        if (status == 404) "Функция не найдена в 1С. Установите расширение 4.1.0 и опубликуйте его HTTP-сервис"
        else "Ошибка ответа 1С: HTTP $status"
    })
}
