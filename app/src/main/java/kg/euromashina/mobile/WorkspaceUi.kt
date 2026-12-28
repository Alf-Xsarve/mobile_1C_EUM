package kg.euromashina.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kg.euromashina.mobile.catalogs.CatalogDetailDialog
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.CatalogLoadingScreen
import kg.euromashina.mobile.catalogs.CatalogScreen
import kg.euromashina.mobile.common.connection.ConnectionScreen
import kg.euromashina.mobile.common.theme.EuroIcon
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
        // The editor has its own bar, so that "Выйти" is not next to unsaved work.
        topBar = { if (!creating) TopAppBar(title = { Column {
            Text("Евромашин", style = if (tab == 1) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
            if (tab != 1) Text(if (state.demoMode) "Учебный режим" else state.account?.username.orEmpty(), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } }, expandedHeight = if (tab == 1) 48.dp else 64.dp,
            actions = { TextButton(onClick = model::logout, enabled = !state.busy) { Text("Выйти") } }) },
        bottomBar = {
            // Labels grow with the font chosen in the phone settings.
            if (!creating) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                NavigationBar(modifier = Modifier.navigationBarsPadding().height(64.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)),
                    containerColor = MaterialTheme.colorScheme.surfaceContainer, windowInsets = WindowInsets(0, 0, 0, 0)) {
                    (listOf("Заказы" to R.drawable.ic_orders, "Справочники" to R.drawable.ic_catalog, "Загрузка" to R.drawable.ic_download) +
                        if (state.canManageConnection) listOf("Подключение" to R.drawable.ic_settings) else emptyList()).forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { EuroIcon(icon) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
            if (state.busy && tab != 2 && !creating) LinearProgressIndicator(Modifier.fillMaxWidth())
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
