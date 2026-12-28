package kg.euromashina.mobile.documents.workorder

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.util.UUID
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.documents.invoice.InvoiceAccounting
import kg.euromashina.mobile.informationregisters.prices.PriceQuote
import org.json.JSONObject

data class WorkOrderLine(
    val item: CatalogItem,
    val quantity: BigDecimal,
    val price: BigDecimal,
    val workDescription: String = "",
    val hourly: Boolean = false,
    /** Only in orders saved by older versions. */
    val quote: PriceQuote? = null,
) {
    val total: BigDecimal get() = quantity.multiply(price).setScale(2, RoundingMode.HALF_UP)
}

enum class WorkOrderStatus(val label: String) {
    DRAFT("В работе"),
    SENDING("Закрывается"),
    SENT("Закрыт"),
    ERROR("Не закрыт"),
    UNCERTAIN("Нужна сверка с 1С");

    /** Nothing was created in 1C, so the order may still be changed. */
    val editable: Boolean get() = this == DRAFT || this == ERROR

    /** The invoice may already exist in 1C, so it is only looked for and never created again. */
    val unconfirmed: Boolean get() = this == SENDING || this == UNCERTAIN
}

/** A work order in the app; closing it creates the invoice in 1C. */
data class WorkOrder(
    val id: String = UUID.randomUUID().toString(),
    val date: String = LocalDateTime.now().withNano(0).toString(),
    val customer: CatalogItem,
    val lines: List<WorkOrderLine>,
    val comment: String = "",
    val status: WorkOrderStatus = WorkOrderStatus.DRAFT,
    val remoteId: String = "",
    val message: String = "",
    val services: List<WorkOrderLine> = emptyList(),
    val contract: CatalogItem? = null,
    val serialNumber: String = "",
    val repairDescription: String = "",
    val accounting: InvoiceAccounting = InvoiceAccounting(),
    val remoteNumber: String = "",
    val exchangePayload: String = "",
    val closedAt: String = "",
) {
    val subtotal: BigDecimal get() = (lines + services).fold(BigDecimal.ZERO) { sum, line -> sum + line.total }

    /** Once the invoice was sent, its own total is shown: older versions added taxes to it. */
    val total: BigDecimal get() {
        if (status.editable || exchangePayload.isBlank()) return subtotal
        return runCatching { JSONObject(exchangePayload).get("СуммаДокумента").toString().toBigDecimal() }.getOrDefault(subtotal)
    }

    fun validateForClosing() {
        validate()
        require(serialNumber.isNotBlank() && repairDescription.isNotBlank()) { "Заполните серийный номер и описание ремонта" }
    }

    fun validate() {
        require(customer.id.isNotBlank() && !customer.isFolder) { "Выберите контрагента, а не папку" }
        require(contract == null || isOwnContract(contract)) { "Выберите договор выбранного контрагента" }
        require(lines.isNotEmpty() || services.isNotEmpty()) { "Добавьте деталь или услугу" }
        require(lines.none { it.item.isService } && services.all { it.item.isService }) { "Разделите детали и услуги по признаку из 1С" }
        require((lines + services).all(::isFilled)) {
            "Укажите деталь или услугу, количество больше нуля и неотрицательную цену"
        }
    }

    private fun isOwnContract(contract: CatalogItem): Boolean =
        !contract.isFolder && contract.id.isNotBlank() && contract.attribute("Owner_Key").equals(customer.id, ignoreCase = true)

    private fun isFilled(line: WorkOrderLine): Boolean =
        line.item.id.isNotBlank() && !line.item.isFolder && line.quantity > BigDecimal.ZERO && line.price >= BigDecimal.ZERO
}
