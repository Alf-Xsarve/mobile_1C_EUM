package kg.euromashina.mobile.catalogs

import kg.euromashina.mobile.catalogs.mobileusersettings.mobileSettings
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.isSignInRejected
import kg.euromashina.mobile.common.exchange.readableError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** Loads the catalogs allowed for the user: after sign-in, every 15 minutes and on request. */
class CatalogSync(private val session: AppSession) {
    private val syncMutex = Mutex()

    fun start() {
        session.launchUntilSignOut { while (session.mutable.value.account != null) { synchronize(); delay(15 * 60_000L) } }
    }

    fun syncNow() {
        if (session.mutable.value.catalogSyncing) return
        session.launchUntilSignOut { synchronize() }
    }

    private suspend fun synchronize() {
        if (session.mutable.value.demoMode || !session.mutable.value.loggedIn) return
        syncMutex.lock()
        val active = session.client ?: run { syncMutex.unlock(); return }
        val database = session.database()
        session.mutable.update { it.copy(catalogSyncing = true, syncError = null) }
        try {
            withContext(Dispatchers.IO) {
                val schema = active.metadata(refresh = true)
                val personal = active.mobileSettings()
                ensureActive()
                if (session.client !== active) return@withContext
                database.restrictCatalogs(personal)
                session.mutable.update { state -> if (session.client === active) state.copy(invoiceFields = personal.invoiceFields,
                    products = state.products.filter { it.group in personal.productGroups },
                    customers = state.customers.filter { it.group in personal.customerGroups }) else state }
                val products = active.groupItems(CatalogKind.PRODUCTS.entity,personal.productGroups,schema) { count -> if (session.client === active) session.mutable.update { it.copy(syncProgress = "Номенклатура: $count") } }
                val customers = active.groupItems(CatalogKind.CUSTOMERS.entity,personal.customerGroups,schema) { count -> if (session.client === active) session.mutable.update { it.copy(syncProgress = "Контрагенты: $count") } }
                val references = EXCHANGE_CATALOGS.associateWith { active.references(it,schema) }
                ensureActive()
                database.replaceCatalogs(products,customers,references,emptyList())
            }
            if (session.client === active) session.reload()
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (session.client === active) {
                if (isSignInRejected(error)) { session.end(); session.mutable.update { it.copy(message = readableError(error)) } }
                else session.mutable.update { it.copy(syncError = readableError(error)) }
            }
        } finally {
            if (session.client === active) session.mutable.update { it.copy(catalogSyncing = false, syncProgress = null) }
            syncMutex.unlock()
        }
    }
}
