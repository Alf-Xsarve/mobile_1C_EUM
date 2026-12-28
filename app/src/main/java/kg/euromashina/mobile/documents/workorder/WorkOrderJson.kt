package kg.euromashina.mobile.documents.workorder

import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting
import kg.euromashina.mobile.documents.invoice.legacyPayloadForMigration
import kg.euromashina.mobile.informationregisters.prices.PriceQuote
import org.json.JSONArray
import org.json.JSONObject

object WorkOrderJson {
    private fun item(item: CatalogItem) = JSONObject().put("id", item.id).put("name", item.name).put("code", item.code)
        .put("parentId", item.parentId).put("isFolder", item.isFolder).put("attributesJson", item.attributesJson)
    private fun item(json: JSONObject) = CatalogItem(json.getString("id"), json.getString("name"), json.optString("code"),
        json.optString("parentId"), json.optBoolean("isFolder"), json.optString("attributesJson", "{}"))

    fun encode(invoice: WorkOrder): String = JSONObject().apply {
        put("exchangePayload", invoice.exchangePayload); put("closedAt", invoice.closedAt)
        put("id", invoice.id); put("date", invoice.date); put("customer", item(invoice.customer))
        put("vehiclePlate", invoice.vehiclePlate); put("repairDescription", invoice.repairDescription)
        put("accounting", invoice.accounting.json()); put("remoteNumber", invoice.remoteNumber)
        put("comment", invoice.comment); put("status", invoice.status.name)
        invoice.contract?.let { put("contract", item(it)) }
        put("remoteId", invoice.remoteId); put("message", invoice.message)
        fun rows(values: List<WorkOrderLine>) = JSONArray().apply {
            values.forEach { line ->
                put(JSONObject().put("item", item(line.item))
                    .put("quantity", line.quantity.toPlainString()).put("price", line.price.toPlainString())
                    .put("workDescription", line.workDescription).put("hourly", line.hourly).put("quote", line.quote?.json()))
            }
        }
        put("lines", rows(invoice.lines))
        put("services", rows(invoice.services))
    }.toString()

    fun decode(text: String): WorkOrder = JSONObject(text).let { json ->
        fun rows(name: String): List<WorkOrderLine> {
            val values = json.optJSONArray(name) ?: JSONArray()
            return (0 until values.length()).map { index ->
                val row = values.getJSONObject(index)
                WorkOrderLine(item(row.getJSONObject("item")), row.getString("quantity").toBigDecimal(), row.getString("price").toBigDecimal(),
                    row.optString("workDescription"), row.optBoolean("hourly"), row.optJSONObject("quote")?.let(PriceQuote::fromJson))
            }
        }
        val oldLines = rows("lines")
        val invoice = WorkOrder(
            id = json.getString("id"), date = json.getString("date"), customer = item(json.getJSONObject("customer")),
            lines = oldLines.filterNot { it.item.isService },
            services = rows("services") + oldLines.filter { it.item.isService },
            comment = json.optString("comment"), status = WorkOrderStatus.valueOf(json.getString("status")),
            remoteId = json.optString("remoteId"), message = json.optString("message"),
            contract = json.optJSONObject("contract")?.let { item(it) },
            vehiclePlate = json.optString("vehiclePlate"), repairDescription = json.optString("repairDescription"),
            accounting = InvoiceAccounting.fromJson(json.optJSONObject("accounting") ?: JSONObject()),
            remoteNumber = json.optString("remoteNumber"),
            exchangePayload = json.optString("exchangePayload"),
            closedAt = json.optString("closedAt"),
        )
        if (!json.has("exchangePayload") && invoice.status in setOf(WorkOrderStatus.SENT,WorkOrderStatus.SENDING,WorkOrderStatus.UNCERTAIN))
            invoice.copy(exchangePayload = legacyPayloadForMigration(invoice)) else invoice
    }
}
