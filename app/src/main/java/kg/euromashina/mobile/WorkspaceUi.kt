package kg.euromashina.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kg.euromashina.mobile.catalogs.CatalogDetailDialog
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.CatalogLoadingScreen
import kg.euromashina.mobile.catalogs.CatalogScreen
import kg.euromashina.mobile.common.connection.ConnectionScreen
import kg.euromashina.mobile.documents.invoice.InvoicePdfDialog
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderDialog
import kg.euromashina.mobile.documents.workorder.WorkOrderEditor
import kg.euromashina.mobile.documents.workorder.WorkOrdersScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkspaceScreen(state: AppState, model: AppViewModel) {
    val tabState = rememberSaveableStateHolder()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.canManageConnection) { if (!state.canManageConnection && tab == 3) tab = 0 }
    var editing by remember { mutableStateOf<WorkOrder?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var detail by remember { mutableStateOf<WorkOrder?>(null) }
    var cardPick by remember { mutableStateOf<((CatalogItem) -> Unit)?>(null) }
    val inspect: (CatalogKind, CatalogItem, ((CatalogItem) -> Unit)?) -> Unit = { kind, item, pick ->
        cardPick = pick
        model.openCatalogDetail(kind, item)
    }
    Scaffold(
        topBar = { TopAppBar(title = { Column {
            Text("Евромашин", fontWeight = FontWeight.Bold, fontSize = if (tab == 1 && !creating) 16.sp else 20.sp)
            if (tab != 1 || creating) Text(if (state.demoMode) "Учебный режим" else state.account?.username.orEmpty(), style = MaterialTheme.typography.labelSmall)
        } }, expandedHeight = if (tab == 1 && !creating) 48.dp else 64.dp,
            actions = { TextButton(onClick = model::logout, enabled = !state.busy) { Text("Выйти", fontSize = 13.sp) } }) },
        bottomBar = {
            if (!creating) NavigationBar(modifier = Modifier.navigationBarsPadding().height(64.dp), windowInsets = WindowInsets(0, 0, 0, 0)) {
                (listOf("Заказы", "Справочники", "Загрузка") + if (state.canManageConnection) listOf("Подключение") else emptyList()).forEachIndexed { index, label ->
                    NavigationBarItem(selected = tab == index, onClick = { tab = index },
                        icon = { Text(listOf("▤", "≡", "↓", "⚙")[index], fontSize = 18.sp) }, label = { Text(label, fontSize = 11.sp, maxLines = 1) })
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.busy && tab != 2) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (creating) {
                key(editing?.id ?: "new") {
                    WorkOrderEditor(state, editing, model::loadContracts, inspect,
                        onCancel = { creating = false; editing = null }, onSave = { order ->
                            model.saveOrder(order) { creating = false; editing = null }
                        })
                }
            } else tabState.SaveableStateProvider(tab) {
                when (tab) {
                    0 -> WorkOrdersScreen(state, onCreate = { editing = null; creating = true }) { detail = it }
                    1 -> CatalogScreen(state) { kind, item -> inspect(kind, item, null) }
                    2 -> CatalogLoadingScreen(state, model::syncCatalogs) { tab = 1 }
                    3 -> if (state.canManageConnection) ConnectionScreen(state, model::checkConnection, model::logout)
                }
            }
        }
    }
    detail?.let { opened ->
        WorkOrderDialog(state.workOrders.firstOrNull { it.id == opened.id } ?: opened, state.invoiceFields, busy = state.busy, demo = state.demoMode,
            onDismiss = { detail = null }, onEdit = { editing = it; creating = true; detail = null },
            onClose = { model.closeOrder(it.id) }, onPdf = { model.openInvoicePdf(it.id) })
    }
    state.invoicePdf?.let { pdf -> InvoicePdfDialog(pdf, state.busy, onRefresh = { model.openInvoicePdf(pdf.orderId, refresh = true) }, onDismiss = model::closeInvoicePdf) }
    state.catalogDetail?.let { card ->
        CatalogDetailDialog(card, onDismiss = { model.closeCatalogDetail(); cardPick = null },
            onRefresh = { model.openCatalogDetail(card.kind, card.item) }, onPick = cardPick?.let { pick ->
                { item -> pick(item); model.closeCatalogDetail(); cardPick = null }
            })
    }
}
