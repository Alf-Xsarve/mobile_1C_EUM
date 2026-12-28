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
        show(ContractState(customer.id, loading = true))
        val saved = withContext(Dispatchers.IO) { database.contracts(customer.id) }
        show(ContractState(customer.id, saved, loading = true, cached = true))
        try {
            val loaded = withContext(Dispatchers.IO) {
                val rows = if (demo) DemoCatalogs.contracts(customer.id) else session.client().contracts(customer.id)
                database.replaceContracts(customer.id, rows)
                rows
            }
            show(ContractState(customer.id, loaded))
        } catch (error: Exception) {
            if (error is CancellationException || (error is ODataException && error.status == 401)) throw error
            show(ContractState(customer.id, saved, error = readableError(error), cached = true))
        }
    }

    private fun show(contracts: ContractState) {
        session.mutable.update { it.copy(contracts = contracts) }
    }
}
