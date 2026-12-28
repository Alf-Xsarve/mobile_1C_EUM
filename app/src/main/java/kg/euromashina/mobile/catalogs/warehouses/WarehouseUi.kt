package kg.euromashina.mobile.catalogs.warehouses

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.ReferenceField

const val WAREHOUSES_ENTITY = "Catalog_Склады"

/** Shown only when 1C lets the user choose. An untouched field gets its default value from 1C. */
@Composable
fun WarehouseField(id: String, references: Map<String, List<CatalogItem>>, onChange: (String) -> Unit) {
    ReferenceField("Склад", id, references[WAREHOUSES_ENTITY].orEmpty(), references[WAREHOUSES_ENTITY].orEmpty(), "invoice-warehouse", onChange)
}
