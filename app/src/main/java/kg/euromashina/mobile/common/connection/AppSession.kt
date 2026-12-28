package kg.euromashina.mobile.common.connection

import android.app.Application
import kg.euromashina.mobile.AppState
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.isSignInRejected
import kg.euromashina.mobile.common.exchange.readableError
import kg.euromashina.mobile.common.storage.LocalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the parts of the application share while a user is signed in: screen state, 1C client and local database. */
class AppSession(val application: Application, private val scope: CoroutineScope, initial: AppState) {
    val mutable = MutableStateFlow(initial)

    /** The password lives only in the memory of the active client. */
    @Volatile var client: ODataClient? = null
    private var store: LocalStore? = null
    private val jobs = mutableListOf<Job>()

    fun client() = checkNotNull(client) { "Войдите под пользователем 1С" }
    fun database() = checkNotNull(store) { "Сначала войдите в приложение" }

    suspend fun openStore(name: String) {
        val opened = withContext(Dispatchers.IO) {
            LocalStore(application, name).also { database ->
                try {
                    database.writableDatabase
                    database.recoverSending()
                } catch (error: Exception) {
                    database.close()
                    throw error
                }
            }
        }
        store?.close()
        store = opened
    }

    fun launchUntilSignOut(action: suspend CoroutineScope.() -> Unit) {
        jobs.removeAll { it.isCompleted }
        jobs += scope.launch(block = action)
    }

    /** Runs one user action at a time and shows its error. A rejected sign-in ends the session. */
    fun perform(action: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, message = null)
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isSignInRejected(error)) end()
                mutable.value = mutable.value.copy(message = readableError(error))
            } finally {
                mutable.value = mutable.value.copy(busy = false, syncProgress = null)
            }
        }
    }

    /** Changes the state only while [active] is still signed in: a late answer must not reach another user's screen. */
    fun updateFor(active: ODataClient, change: (AppState) -> AppState) {
        mutable.update { state -> if (client === active) change(state) else state }
    }

    suspend fun reload() {
        val database = database()
        val refresh: (AppState) -> AppState = withContext(Dispatchers.IO) {
            val workOrders = database.workOrders()
            val products = database.catalog("products")
            val customers = database.catalog("customers")
            val references = database.references()
            val updatedAt = database.lastCatalogSync()
            return@withContext { state ->
                state.copy(
                    workOrders = workOrders,
                    products = products,
                    customers = customers,
                    references = references,
                    lastCatalogSync = updatedAt,
                )
            }
        }
        mutable.update(refresh)
    }

    fun end() {
        close()
        // Wipe visible catalogs, documents, selections and metadata when switching accounts.
        mutable.value = AppState(settings = mutable.value.settings)
    }

    fun close() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        client = null
        store?.close()
        store = null
    }
}
