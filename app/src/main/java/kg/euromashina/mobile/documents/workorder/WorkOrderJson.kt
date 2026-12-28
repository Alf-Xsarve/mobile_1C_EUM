package kg.euromashina.mobile.documents.workorder

import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting
import kg.euromashina.mobile.documents.invoice.legacyPayloadForMigration
import kg.euromashina.mobile.informationregisters.prices.PriceQuote
import org.json.JSONArray
import org.json.JSONObject

/** A work order as it is stored on the phone. Orders saved by all older versions must stay readable. */
object WorkOrderJson {
    fun encode(order: WorkOrder): String = JSONObject()
        .put("exchangePayload", order.exchangePayload)
        .put("closedAt", order.closedAt)
        .put("id", order.id)
        .put("date", order.date)
        .put("customer", encodeItem(order.customer))
        // The key is kept from earlier versions, so that saved orders can be read.
        .put("vehiclePlate", order.serialNumber)
        .put("repairDescription", order.repairDescription)
        .put("accounting", order.accounting.json())
        .put("remoteNumber", order.remoteNumber)
        .put("comment", order.comment)
        .put("status", order.status.name)
        .put("contract", order.contract?.let(::encodeItem))
        .put("remoteId", order.remoteId)
        .put("message", order.message)
        .put("lines", encodeLines(order.lines))
        .put("services", encodeLines(order.services))
        .toString()

    fun decode(text: String): WorkOrder {
        val json = JSONObject(text)
        // The first versions kept parts and services in one list.
        val (services, parts) = decodeLines(json, "lines").partition { it.item.isService }
        val order = WorkOrder(
            id = json.getString("id"),
            date = json.getString("date"),
            customer = decodeItem(json.getJSONObject("customer")),
            lines = parts,
            services = decodeLines(json, "services") + services,
            comment = json.optString("comment"),
            status = WorkOrderStatus.valueOf(json.getString("status")),
            remoteId = json.optString("remoteId"),
            message = json.optString("message"),
            contract = json.optJSONObject("contract")?.let(::decodeItem),
            serialNumber = json.optString("vehiclePlate"),
            repairDescription = json.optString("repairDescription"),
            accounting = InvoiceAccounting.fromJson(json.optJSONObject("accounting") ?: JSONObject()),
            remoteNumber = json.optString("remoteNumber"),
            exchangePayload = json.optString("exchangePayload"),
            closedAt = json.optString("closedAt"),
        )
        // Before 0.8 the sent request was not saved, so it is restored by the old rules to check the invoice in 1C.
        if (json.has("exchangePayload") || order.status.editable) return order
        return order.copy(exchangePayload = legacyPayloadForMigration(order))
    }

    private fun encodeItem(item: CatalogItem) = JSONObject()
        .put("id", item.id)
        .put("name", item.name)
        .put("code", item.code)
        .put("parentId", item.parentId)
        .put("isFolder", item.isFolder)
        .put("attributesJson", item.attributesJson)

    private fun decodeItem(json: JSONObject) = CatalogItem(
        id = json.getString("id"),
        name = json.getString("name"),
        code = json.optString("code"),
        parentId = json.optString("parentId"),
        isFolder = json.optBoolean("isFolder"),
        attributesJson = json.optString("attributesJson", "{}"),
    )

    private fun encodeLines(lines: List<WorkOrderLine>) = JSONArray().apply {
        lines.forEach { line ->
            put(JSONObject()
                .put("item", encodeItem(line.item))
                .put("quantity", line.quantity.toPlainString())
                .put("price", line.price.toPlainString())
                .put("workDescription", line.workDescription)
                .put("hourly", line.hourly)
                .put("quote", line.quote?.json()))
        }
    }

    private fun decodeLines(order: JSONObject, name: String): List<WorkOrderLine> {
        val rows = order.optJSONArray(name) ?: return emptyList()
        return (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            WorkOrderLine(
                item = decodeItem(row.getJSONObject("item")),
                quantity = row.getString("quantity").toBigDecimal(),
                price = row.getString("price").toBigDecimal(),
                workDescription = row.optString("workDescription"),
                hourly = row.optBoolean("hourly"),
                quote = row.optJSONObject("quote")?.let(PriceQuote::fromJson),
            )
        }
    }
}
