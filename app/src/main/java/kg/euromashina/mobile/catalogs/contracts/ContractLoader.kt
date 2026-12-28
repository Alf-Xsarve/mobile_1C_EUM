package kg.euromashina.mobile.catalogs.contracts

import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.DemoCatalogs
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.isSignInRejected
import kg.euromashina.mobile.common.exchange.readableError
import kg.euromashina.mobile.documents.invoice.invoiceDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** What the editor needs to know about the chosen customer: contracts and the organisation that issues the invoice. */
class ContractLoader(private val session: AppSession) {
    fun load(customer: CatalogItem) = session.perform {
        require(session.mutable.value.loggedIn && !customer.isFolder)
        val fields = session.mutable.value.invoiceFields
        show(ContractState(customer.id, loading = true))
        val organization = if (fields.bank) organization(customer.id) else ""
        if (fields.contract) loadContracts(customer.id, organization)
        else show(ContractState(customer.id, organization = organization))
    }

    /** Saved contracts first, then a fresh list from 1C. */
    private suspend fun loadContracts(customerId: String, organization: String) {
        val database = session.database()
        val demo = session.mutable.value.demoMode
        val saved = withContext(Dispatchers.IO) { database.contracts(customerId) }
        show(ContractState(customerId, saved, loading = true, cached = true, organization = organization))
        try {
            val loaded = withContext(Dispatchers.IO) {
                val rows = if (demo) DemoCatalogs.contracts(customerId) else session.client().contracts(customerId)
                database.replaceContracts(customerId, rows)
                rows
            }
            show(ContractState(customerId, loaded, organization = organization))
        } catch (error: Exception) {
            if (error is CancellationException || isSignInRejected(error)) throw error
            show(ContractState(customerId, saved, error = readableError(error), cached = true, organization = organization))
        }
    }

    /** Without an answer all accounts are offered; 1C checks the choice again when the work order is closed. */
    private suspend fun organization(customerId: String): String {
        if (session.mutable.value.demoMode) return ""
        return try {
            withContext(Dispatchers.IO) { session.client().invoiceDetails(customerId).organization }
        } catch (error: Exception) {
            if (error is CancellationException || isSignInRejected(error)) throw error
            ""
        }
    }

    private fun show(contracts: ContractState) {
        session.mutable.update { it.copy(contracts = contracts) }
    }
}
