package kg.euromashina.mobile.documents.workorder

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kg.euromashina.mobile.R
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.displayDate
import kg.euromashina.mobile.common.displayMoney
import kg.euromashina.mobile.common.theme.*

@Composable
private fun OrderText(title: String, text: String) = Column(verticalArrangement = Arrangement.spacedBy(Dimens.tiny)) {
    Hint(title)
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

@Composable
fun WorkOrderDialog(order: WorkOrder, fields: InvoiceFields, busy: Boolean, demo: Boolean, onDismiss: () -> Unit,
    onEdit: (WorkOrder) -> Unit, onClose: (WorkOrder) -> Unit, onPdf: (WorkOrder) -> Unit) {
    var confirming by remember(order.id) { mutableStateOf(false) }
    val editable = order.status in setOf(WorkOrderStatus.DRAFT, WorkOrderStatus.ERROR)
    FullScreenDialog("Заказ-наряд", onDismiss, actions = {
        if (editable) TextButton(onClick = { onEdit(order) }, enabled = !busy) { Text("Изменить") }
    }) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.screen, vertical = Dimens.small),
            verticalArrangement = Arrangement.spacedBy(Dimens.screen)) {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.small)) {
                Text(order.vehiclePlate.ifBlank { "Без госномера" }, style = MaterialTheme.typography.headlineMedium)
                Text(order.customer.name, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.gap), verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(order.status)
                    Text(displayDate(order.date), style = MaterialTheme.typography.bodyMedium)
                }
                if (order.remoteNumber.isNotBlank()) Text("Счёт 1С № ${order.remoteNumber}", style = MaterialTheme.typography.bodyMedium)
            }
            if (order.status != WorkOrderStatus.SENT && order.message.isNotBlank()) ErrorNote(order.message)
            if (order.repairDescription.isNotBlank()) OrderText("Описание ремонта", order.repairDescription)
            if (fields.contract) OrderText("Договор", order.contract?.name ?: "По умолчанию")
            listOf("Детали для ремонта" to order.lines, "Услуги" to order.services).forEach { (title, rows) ->
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.small)) {
                    SectionTitle(title)
                    if (rows.isEmpty()) Hint("Не добавлены") else Panel {
                        rows.forEachIndexed { index, line ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            LineRow(line, Modifier.padding(Dimens.gap))
                        }
                    }
                }
            }
            if (order.comment.isNotBlank()) OrderText("Комментарий", order.comment)
        }
        BottomPanel {
            OrderTotal(order.total)
            val wide = Modifier.fillMaxWidth()
            when {
                order.status == WorkOrderStatus.SENT -> MainButton("Открыть счёт (PDF)", { onPdf(order) }, wide.testTag("order-pdf"), !busy, R.drawable.ic_orders)
                editable -> MainButton("Закрыть заказ-наряд", { confirming = true }, wide.testTag("order-close"), !busy && !demo)
                // The request may have reached 1C, so only a search is allowed here, never a second invoice.
                else -> MainButton("Проверить в 1С", { onClose(order) }, wide.testTag("order-check"), !busy, R.drawable.ic_refresh)
            }
            if (demo && editable) Hint("В учебном режиме счёт в 1С не создаётся.")
        }
    }
    if (confirming) AlertDialog(onDismissRequest = { confirming = false }, title = { Text("Закрыть заказ-наряд?") },
        text = { Text("В 1С будет создан счёт на ${order.total.displayMoney()}. После закрытия изменить заказ-наряд нельзя.") },
        confirmButton = { TextButton(onClick = { confirming = false; onClose(order) }, modifier = Modifier.testTag("order-close-confirm")) { Text("Закрыть") } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Отмена") } })
}
