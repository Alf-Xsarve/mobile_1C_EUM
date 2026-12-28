package kg.euromashina.mobile.catalogs.contracts

import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.DemoCatalogs
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.ODataException
import kg.euromashina.mobile.common.exchange.readableError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Contracts of the chosen customer: saved ones first, then a fresh list from 1C. */
class ContractLoader(private val session: AppSession) {
    fun load(customer: CatalogItem) = session.perform {
        require(session.mutable.value.loggedIn && !customer.isFolder)
        val database = session.database()
        val demo = session.mutable.value.demoMode
        session.mutable.update { it.copy(contracts = ContractState(customerId = customer.id, loading = true)) }
        val cached = withContext(Dispatchers.IO) { database.contracts(customer.id) }
        session.mutable.update { it.copy(contracts = ContractState(customer.id, cached, loading = true, cached = true)) }
        try {
            val rows = withContext(Dispatchers.IO) {
                val loaded = if (demo) DemoCatalogs.contracts(customer.id) else session.client().contracts(customer.id)
                database.replaceContracts(customer.id, loaded)
                loaded
            }
            session.mutable.update { it.copy(contracts = ContractState(customer.id, rows)) }
        } catch (error: Exception) {
            if (error is CancellationException || (error is ODataException && error.status == 401)) throw error
            session.mutable.update { it.copy(contracts = ContractState(customer.id, cached, error = readableError(error), cached = true)) }
        }
    }
}
