package kg.euromashina.mobile.catalogs.bankaccounts

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.ReferenceField

const val BANK_ACCOUNTS_ENTITY = "Catalog_БанковскиеСчета"

/** Accounts of the organisation that issues the invoice; all organisations when it is not known yet. */
private fun organizationAccounts(rows: List<CatalogItem>, organization: String) = rows.filter {
    it.attribute("Owner_Type").endsWith("Catalog_Организации") && (organization.isBlank() || it.attribute("Owner").equals(organization, true))
}

/** Shown only when 1C lets the user choose. An untouched field gets its default value from 1C. */
@Composable
fun BankAccountField(id: String, organization: String, references: Map<String, List<CatalogItem>>, onChange: (String) -> Unit) {
    ReferenceField("Банковский счёт", id, references[BANK_ACCOUNTS_ENTITY].orEmpty(), organizationAccounts(references[BANK_ACCOUNTS_ENTITY].orEmpty(), organization), "invoice-bank", onChange)
}
