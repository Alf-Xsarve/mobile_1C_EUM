package kg.euromashina.mobile.documents.workorder

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.common.money

@Composable
fun WorkOrdersScreen(state: AppState, onCreate: () -> Unit, onOpen: (WorkOrder) -> Unit) {
    var showClosed by rememberSaveable { mutableStateOf(false) }
    val (closed, open) = remember(state.workOrders) { state.workOrders.partition { it.status == WorkOrderStatus.SENT } }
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
                            if (order.status in setOf(WorkOrderStatus.ERROR, WorkOrderStatus.UNCERTAIN) && order.message.isNotBlank())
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
