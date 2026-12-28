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
    val quote: PriceQuote? = null,
) {
    val total: BigDecimal get() = quantity.multiply(price).setScale(2, RoundingMode.HALF_UP)
}

enum class WorkOrderStatus(val label: String) {
    DRAFT("В работе"), SENDING("Закрывается"), SENT("Закрыт"),
    ERROR("Не закрыт"), UNCERTAIN("Нужна сверка с 1С"),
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
    val vehiclePlate: String = "",
    val repairDescription: String = "",
    val accounting: InvoiceAccounting = InvoiceAccounting(),
    val remoteNumber: String = "",
    val exchangePayload: String = "",
    val closedAt: String = "",
) {
    val subtotal: BigDecimal get() = (lines + services).fold(BigDecimal.ZERO) { sum, line -> sum + line.total }

    val total: BigDecimal get() = if (status in setOf(WorkOrderStatus.SENT,WorkOrderStatus.SENDING,WorkOrderStatus.UNCERTAIN) && exchangePayload.isNotBlank())
        runCatching { JSONObject(exchangePayload).get("СуммаДокумента").toString().toBigDecimal() }.getOrDefault(subtotal) else subtotal

    fun validateForClosing() {
        validate()
        require(vehiclePlate.isNotBlank() && repairDescription.isNotBlank()) { "Заполните госномер и описание ремонта" }
    }

    fun validate() {
        require(customer.id.isNotBlank() && !customer.isFolder) { "Выберите контрагента, а не папку" }
        require(contract == null || (!contract.isFolder && contract.id.isNotBlank() && contract.attribute("Owner_Key").equals(customer.id, ignoreCase = true))) {
            "Выберите договор выбранного контрагента"
        }
        require(lines.isNotEmpty() || services.isNotEmpty()) { "Добавьте деталь или услугу" }
        require(lines.none { it.item.isService } && services.all { it.item.isService }) { "Разделите детали и услуги по признаку из 1С" }
        require((lines + services).all { it.item.id.isNotBlank() && !it.item.isFolder && it.quantity > BigDecimal.ZERO && it.price >= BigDecimal.ZERO }) {
            "Укажите деталь или услугу, количество больше нуля и неотрицательную цену"
        }
    }
}
