package kg.euromashina.mobile.catalogs.bankaccounts

import androidx.compose.runtime.Composable
import kg.euromashina.mobile.catalogs.BANK_ACCOUNTS_ENTITY
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.ORGANIZATIONS_ENTITY
import kg.euromashina.mobile.catalogs.ReferenceField

/** Accounts of the organisation that issues the invoice; all organisations when it is not known yet. */
private fun organizationAccounts(accounts: List<CatalogItem>, organization: String) = accounts.filter {
    it.attribute("Owner_Type").endsWith(ORGANIZATIONS_ENTITY) &&
        (organization.isBlank() || it.attribute("Owner").equals(organization, ignoreCase = true))
}

/** Shown only when 1C lets the user choose. An untouched field means the main account of the organisation. */
@Composable
fun BankAccountField(id: String, organization: String, references: Map<String, List<CatalogItem>>, onChange: (String) -> Unit) {
    val accounts = references[BANK_ACCOUNTS_ENTITY].orEmpty()
    ReferenceField("Банковский счёт", id, accounts, organizationAccounts(accounts, organization), "invoice-bank", "Основной", onChange)
}
