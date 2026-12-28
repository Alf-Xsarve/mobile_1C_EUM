package kg.euromashina.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.data.*

@Composable
fun WorkOrdersScreen(state: AppState, onCreate: () -> Unit, onOpen: (Invoice) -> Unit) {
    var showClosed by rememberSaveable { mutableStateOf(false) }
    val (closed, open) = remember(state.invoices) { state.invoices.partition { it.status == InvoiceStatus.SENT } }
    val rows = if (showClosed) closed else open
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Заказ-наряды", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Button(onClick = onCreate, enabled = !state.busy && state.customers.any { !it.isFolder } && state.products.any { !it.isFolder }, modifier = Modifier.fillMaxWidth()) {
            Text("Создать заказ-наряд")
        }
        if (state.customers.isEmpty() || state.products.isEmpty()) {
            Text("Сначала загрузите справочники на вкладке «Загрузка».", color = MaterialTheme.colorScheme.primary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showClosed, onClick = { showClosed = false }, label = { Text("В работе (${open.size})") }, modifier = Modifier.testTag("orders-open"))
            FilterChip(selected = showClosed, onClick = { showClosed = true }, label = { Text("Закрытые (${closed.size})") }, modifier = Modifier.testTag("orders-closed"))
        }
        if (rows.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(if (showClosed) "Закрытых заказ-нарядов пока нет" else "Нет заказ-нарядов в работе") }
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows, key = { it.id }) { order ->
                OutlinedCard(Modifier.fillMaxWidth().clickable { onOpen(order) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(order.customer.name, fontWeight = FontWeight.SemiBold)
                            Text(listOf(order.vehiclePlate, order.date.take(10)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            if (order.remoteNumber.isNotBlank()) Text("Счёт № ${order.remoteNumber}", style = MaterialTheme.typography.bodySmall)
                            if (order.status in setOf(InvoiceStatus.ERROR, InvoiceStatus.UNCERTAIN) && order.message.isNotBlank())
                                Text(order.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            Text(order.status.label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(order.total.money(), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun WorkOrderDialog(order: Invoice, fields: InvoiceFields, busy: Boolean, demo: Boolean, onDismiss: () -> Unit,
    onEdit: (Invoice) -> Unit, onClose: (Invoice) -> Unit, onPdf: (Invoice) -> Unit) {
    var confirming by remember(order.id) { mutableStateOf(false) }
    val editable = order.status in setOf(InvoiceStatus.DRAFT, InvoiceStatus.ERROR)
    if (confirming) {
        AlertDialog(onDismissRequest = { confirming = false }, title = { Text("Закрыть заказ-наряд?") },
            text = { Text("В 1С будет создан счёт на ${order.total.money()} KGS. После закрытия изменить заказ-наряд нельзя.") },
            confirmButton = { TextButton(onClick = { confirming = false; onClose(order) }, modifier = Modifier.testTag("order-close-confirm")) { Text("Закрыть") } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Отмена") } })
        return
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Заказ-наряд ${order.vehiclePlate}".trim()) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(order.customer.name)
            if (fields.contract) Text("Договор: ${order.contract?.name ?: "по умолчанию"}")
            if (order.repairDescription.isNotBlank()) Text(order.repairDescription)
            Text("${order.date.take(10)} · ${order.status.label}")
            if (order.remoteNumber.isNotBlank()) Text("Счёт 1С № ${order.remoteNumber}")
            if (order.status != InvoiceStatus.SENT && order.message.isNotBlank()) Text(order.message, color = MaterialTheme.colorScheme.error)
            listOf("Детали для ремонта" to order.lines, "Услуги" to order.services).forEach { (title, rows) ->
                Text(title, fontWeight = FontWeight.Bold)
                if (rows.isEmpty()) Text("Не добавлены")
                rows.forEach { line -> Text("${line.workDescription.ifBlank { line.item.name }}\n${line.quantity.toPlainString()} ${if (line.hourly) "ч" else "ед."} × ${line.price.money()} = ${line.total.money()}") }
            }
            Text("Итого: ${order.total.money()} KGS", fontWeight = FontWeight.Bold)
            if (order.comment.isNotBlank()) Text(order.comment)
            when {
                order.status == InvoiceStatus.SENT -> Button(onClick = { onPdf(order) }, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("order-pdf")) { Text("Открыть счёт (PDF)") }
                editable -> Button(onClick = { confirming = true }, enabled = !busy && !demo, modifier = Modifier.fillMaxWidth().testTag("order-close")) { Text("Закрыть заказ-наряд") }
                // The request may have reached 1C, so only a search is allowed here, never a second invoice.
                else -> Button(onClick = { onClose(order) }, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("order-check")) { Text("Проверить в 1С") }
            }
            if (demo && editable) Text("В учебном режиме счёт в 1С не создаётся.", style = MaterialTheme.typography.bodySmall)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Назад") } },
        dismissButton = { if (editable) TextButton(onClick = { onEdit(order) }, enabled = !busy) { Text("Изменить") } })
}
