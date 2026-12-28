package kg.euromashina.mobile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kg.euromashina.mobile.catalogs.CatalogCards
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.CatalogSync
import kg.euromashina.mobile.catalogs.contracts.ContractLoader
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.connection.ConnectionSettings
import kg.euromashina.mobile.common.connection.SignIn
import kg.euromashina.mobile.common.connection.savedUrl
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.documents.invoice.InvoicePdfs
import kg.euromashina.mobile.documents.workorder.WorkOrder
import kg.euromashina.mobile.documents.workorder.WorkOrders
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Entry point of the screens. The work itself is in the folder of each object. */
class AppViewModel @JvmOverloads constructor(
    application: Application,
    clientFactory: (ConnectionSettings, String) -> ODataClient = { settings, password ->
        ODataClient(settings, password, BuildConfig.DEBUG)
    },
) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("connection", 0)
    private val savedSettings = ConnectionSettings(savedUrl(preferences), preferences.getString("username", "").orEmpty())
    private val session = AppSession(application, viewModelScope, AppState(settings = savedSettings))
    private val catalogSync = CatalogSync(session)
    private val catalogCards = CatalogCards(session)
    private val contractLoader = ContractLoader(session)
    private val invoicePdfs = InvoicePdfs(session)
    private val workOrders = WorkOrders(session, invoicePdfs)
    private val signIn = SignIn(session, preferences, catalogSync, clientFactory)

    val state = session.mutable.asStateFlow()

    fun dismissMessage() {
        session.mutable.update { it.copy(message = null) }
    }

    fun login(url: String, username: String, password: String) = signIn.login(url, username, password)
    fun loginByQr(text: String) = signIn.loginByQr(text)
    fun confirmQr() = signIn.confirmQr()
    fun cancelQr() = signIn.cancelQr()
    fun openDemo() = signIn.openDemo()
    fun authorizeConnectionSettings(username: String, password: String) = signIn.authorizeConnectionSettings(username, password)
    fun lockConnectionSettings() = signIn.lockConnectionSettings()
    fun checkConnection() = signIn.checkConnection()
    fun logout() {
        if (!session.mutable.value.busy) session.end()
    }

    fun syncCatalogs() = catalogSync.syncNow()
    fun openCatalogDetail(kind: CatalogKind, item: CatalogItem) = catalogCards.open(kind, item)
    fun closeCatalogDetail() = catalogCards.close()
    fun loadContracts(customer: CatalogItem) = contractLoader.load(customer)

    fun saveOrder(order: WorkOrder, onSaved: () -> Unit) = workOrders.save(order, onSaved)
    fun closeOrder(id: String) = workOrders.close(id)
    fun openInvoicePdf(id: String, refresh: Boolean = false) = invoicePdfs.open(id, refresh)
    fun closeInvoicePdf() = invoicePdfs.close()

    override fun onCleared() = session.close()
}
