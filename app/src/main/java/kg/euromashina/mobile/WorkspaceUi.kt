package kg.euromashina.mobile

import androidx.annotation.DrawableRes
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
import kg.euromashina.mobile.catalogs.CatalogLoadingScreen
import kg.euromashina.mobile.catalogs.CatalogScreen
import kg.euromashina.mobile.catalogs.InspectItem
import kg.euromashina.mobile.common.connection.ConnectionScreen
import kg.euromashina.mobile.common.theme.EuroIcon
import kg.euromashina.mobile.documents.invoice.InvoicePdfDialog
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrderDialog
import kg.euromashina.mobile.documents.workorder.WorkOrderEditor
import kg.euromashina.mobile.documents.workorder.WorkOrdersScreen

private enum class WorkspaceTab(val title: String, @param:DrawableRes val icon: Int) {
    ORDERS("Заказы", R.drawable.ic_orders),
    CATALOGS("Справочники", R.drawable.ic_catalog),
    LOADING("Загрузка", R.drawable.ic_download),
    CONNECTION("Подключение", R.drawable.ic_settings),
}

@Composable
internal fun WorkspaceScreen(state: AppState, model: AppViewModel) {
    val tabState = rememberSaveableStateHolder()
    var tab by rememberSaveable { mutableStateOf(WorkspaceTab.ORDERS) }
    LaunchedEffect(state.canManageConnection) {
        if (!state.canManageConnection && tab == WorkspaceTab.CONNECTION) tab = WorkspaceTab.ORDERS
    }
    // The editor is open while [editorOpen]; [edited] is null in it for a new order.
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var edited by remember { mutableStateOf<WorkOrder?>(null) }
    var shownOrder by remember { mutableStateOf<WorkOrder?>(null) }
    var cardPick by remember { mutableStateOf<((CatalogItem) -> Unit)?>(null) }
    val openEditor: (WorkOrder?) -> Unit = { order ->
        edited = order
        editorOpen = true
    }
    val closeEditor = {
        editorOpen = false
        edited = null
    }
    val inspect: InspectItem = { kind, item, pick ->
        cardPick = pick
        model.openCatalogDetail(kind, item)
    }
    Scaffold(
        // The editor has its own bar, so that "Выйти" is not next to unsaved work.
        topBar = { if (!editorOpen) WorkspaceBar(state, compact = tab == WorkspaceTab.CATALOGS, model::logout) },
        bottomBar = { if (!editorOpen) TabBar(tab, state.canManageConnection) { tab = it } },
    ) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
            if (state.busy && tab != WorkspaceTab.LOADING && !editorOpen) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (editorOpen) key(edited?.id ?: "new") {
                WorkOrderEditor(
                    state,
                    edited,
                    model::loadContracts,
                    inspect,
                    onCancel = closeEditor,
                    onSave = { order -> model.saveOrder(order, onSaved = closeEditor) },
                )
            } else tabState.SaveableStateProvider(tab) {
                when (tab) {
                    WorkspaceTab.ORDERS -> WorkOrdersScreen(state, onCreate = { openEditor(null) }) { shownOrder = it }
                    WorkspaceTab.CATALOGS -> CatalogScreen(state) { kind, item -> inspect(kind, item, null) }
                    WorkspaceTab.LOADING -> CatalogLoadingScreen(state, model::syncCatalogs) { tab = WorkspaceTab.CATALOGS }
                    WorkspaceTab.CONNECTION ->
                        if (state.canManageConnection) ConnectionScreen(state, model::checkConnection, model::logout)
                }
            }
        }
    }
    shownOrder?.let { opened ->
        WorkOrderDialog(
            // The status changes while the card is open.
            state.workOrders.firstOrNull { it.id == opened.id } ?: opened,
            state.invoiceFields,
            busy = state.busy,
            demo = state.demoMode,
            onDismiss = { shownOrder = null },
            onEdit = {
                openEditor(it)
                shownOrder = null
            },
            onClose = { model.closeOrder(it.id) },
            onPdf = { model.openInvoicePdf(it.id) },
        )
    }
    state.invoicePdf?.let { pdf ->
        InvoicePdfDialog(
            pdf,
            state.busy,
            onRefresh = { model.openInvoicePdf(pdf.orderId, refresh = true) },
            onDismiss = model::closeInvoicePdf,
        )
    }
    state.catalogDetail?.let { card ->
        val closeCard = {
            model.closeCatalogDetail()
            cardPick = null
        }
        CatalogDetailDialog(
            card,
            onDismiss = closeCard,
            onRefresh = { model.openCatalogDetail(card.kind, card.item) },
            onPick = cardPick?.let { pick ->
                { item ->
                    pick(item)
                    closeCard()
                }
            },
        )
    }
}

/** [compact] leaves more room for a long list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceBar(state: AppState, compact: Boolean, onLogout: () -> Unit) = TopAppBar(
    title = {
        Column {
            val typography = MaterialTheme.typography
            Text("Евромашин", style = if (compact) typography.titleMedium else typography.titleLarge)
            if (!compact) Text(
                if (state.demoMode) "Учебный режим" else state.account?.username.orEmpty(),
                style = typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    },
    expandedHeight = if (compact) 48.dp else 64.dp,
    actions = { TextButton(onClick = onLogout, enabled = !state.busy) { Text("Выйти") } },
)

@Composable
private fun TabBar(selected: WorkspaceTab, canManageConnection: Boolean, onSelect: (WorkspaceTab) -> Unit) {
    // Labels grow with the font chosen in the phone settings.
    val height = 64.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        NavigationBar(
            modifier = Modifier.navigationBarsPadding().height(height),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            WorkspaceTab.entries.filter { it != WorkspaceTab.CONNECTION || canManageConnection }.forEach { tab ->
                NavigationBarItem(
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    icon = { EuroIcon(tab.icon) },
                    label = {
                        Text(
                            tab.title,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}
