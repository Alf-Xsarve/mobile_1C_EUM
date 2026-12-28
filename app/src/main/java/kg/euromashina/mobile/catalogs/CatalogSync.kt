package kg.euromashina.mobile.catalogs

import kg.euromashina.mobile.catalogs.mobileusersettings.MobileCatalogSettings
import kg.euromashina.mobile.catalogs.mobileusersettings.mobileSettings
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.isSignInRejected
import kg.euromashina.mobile.common.exchange.readableError
import kg.euromashina.mobile.common.storage.LocalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val SYNC_INTERVAL = 15 * 60_000L

/** Loads the catalogs allowed for the user: after sign-in, every 15 minutes and on request. */
class CatalogSync(private val session: AppSession) {
    private val syncMutex = Mutex()

    fun start() = session.launchUntilSignOut {
        while (session.mutable.value.account != null) {
            synchronize()
            delay(SYNC_INTERVAL)
        }
    }

    fun syncNow() {
        if (session.mutable.value.catalogSyncing) return
        session.launchUntilSignOut { synchronize() }
    }

    private suspend fun synchronize() {
        if (session.mutable.value.demoMode || !session.mutable.value.loggedIn) return
        syncMutex.withLock {
            val active = session.client ?: return
            val database = session.database()
            session.mutable.update { it.copy(catalogSyncing = true, syncError = null) }
            try {
                withContext(Dispatchers.IO) { load(active, database) }
                if (session.client === active) session.reload()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (session.client === active) showError(error)
            } finally {
                session.updateFor(active) { it.copy(catalogSyncing = false, syncProgress = null) }
            }
        }
    }

    private suspend fun load(active: ODataClient, database: LocalStore) {
        val schema = active.metadata(refresh = true)
        val personal = active.mobileSettings()
        currentCoroutineContext().ensureActive()
        if (session.client !== active) return
        applyPermissions(active, database, personal)
        val products = active.groupItems(CatalogKind.PRODUCTS.entity, personal.productGroups, schema) { count ->
            session.updateFor(active) { it.copy(syncProgress = "Номенклатура: $count") }
        }
        val customers = active.groupItems(CatalogKind.CUSTOMERS.entity, personal.customerGroups, schema) { count ->
            session.updateFor(active) { it.copy(syncProgress = "Контрагенты: $count") }
        }
        val references = EXCHANGE_CATALOGS.associateWith { active.references(it, schema) }
        currentCoroutineContext().ensureActive()
        database.replaceCatalogs(products, customers, references)
    }

    /** Revoked folders disappear at once, even if the catalogs cannot be loaded afterwards. */
    private fun applyPermissions(active: ODataClient, database: LocalStore, personal: MobileCatalogSettings) {
        database.restrictCatalogs(personal)
        session.updateFor(active) { state ->
            state.copy(
                invoiceFields = personal.invoiceFields,
                products = state.products.filter { it.group in personal.productGroups },
                customers = state.customers.filter { it.group in personal.customerGroups },
            )
        }
    }

    private fun showError(error: Exception) {
        if (isSignInRejected(error)) {
            session.end()
            session.mutable.update { it.copy(message = readableError(error)) }
        } else session.mutable.update { it.copy(syncError = readableError(error)) }
    }
}
