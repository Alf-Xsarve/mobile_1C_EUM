package kg.euromashina.mobile.documents.workorder

import java.time.LocalDateTime
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.contracts.CONTRACTS_ENTITY
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting
import kg.euromashina.mobile.documents.invoice.invoiceDetails

/** Closing a work order: 1C supplies the hidden fields, then the usual invoice payload can be built. */
fun completeWorkOrder(
    client: ODataClient,
    order: WorkOrder,
    fields: InvoiceFields,
    currency: String,
    closedAt: String = LocalDateTime.now().withNano(0).toString(),
): WorkOrder {
    order.validateForClosing()
    // Only what the user may choose now is sent: the permission could be revoked after the choice.
    val details = client.invoiceDetails(
        customer = order.customer.id,
        contract = if (fields.contract) order.contract?.id.orEmpty() else "",
        warehouse = if (fields.warehouse) order.accounting.warehouse else "",
        bank = if (fields.bank) order.accounting.bank else "",
    )
    require(order.lines.isEmpty() || details.warehouse.isNotBlank()) {
        if (fields.warehouse) "Выберите склад: он нужен для деталей"
        else "Для деталей нужен склад. Укажите склад по умолчанию в настройках мобильного пользователя в 1С"
    }
    val contract = CatalogItem.fromOData(client.record(CONTRACTS_ENTITY, details.contract))
    val accounting = InvoiceAccounting(
        organization = details.organization,
        warehouse = details.warehouse,
        bank = details.bank,
        currency = currency,
        priceType = contract.attribute("ТипЦен_Key"),
    )
    return order.copy(contract = contract, closedAt = closedAt, accounting = accounting)
}
