package kg.euromashina.mobile

import kg.euromashina.mobile.catalogs.CatalogDetailState
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.contracts.ContractState
import kg.euromashina.mobile.catalogs.mobileusersettings.InvoiceFields
import kg.euromashina.mobile.common.connection.AccountIdentity
import kg.euromashina.mobile.common.connection.ConnectionSettings
import kg.euromashina.mobile.common.connection.QrLogin
import kg.euromashina.mobile.documents.invoice.InvoicePdf
import kg.euromashina.mobile.documents.workorder.WorkOrder

data class AppState(
    val workOrders: List<WorkOrder> = emptyList(),
    val products: List<CatalogItem> = emptyList(),
    val customers: List<CatalogItem> = emptyList(),
    val invoiceFields: InvoiceFields = InvoiceFields(),
    val invoicePdf: InvoicePdf? = null,
    val settings: ConnectionSettings = ConnectionSettings(),
    val account: AccountIdentity? = null,
    val demoMode: Boolean = false,
    val connectionEditorAuthorized: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val entityNames: List<String> = emptyList(),
    val lastCatalogSync: Long = 0,
    val syncProgress: String? = null,
    val catalogDetail: CatalogDetailState? = null,
    val contracts: ContractState = ContractState(),
    val references: Map<String, List<CatalogItem>> = emptyMap(),
    val catalogSyncing: Boolean = false,
    val syncError: String? = null,
    val pendingQr: QrLogin? = null,
) {
    val canManageConnection: Boolean get() = !demoMode && account?.isProgrammer == true
    val loggedIn: Boolean get() = account != null || demoMode
}
