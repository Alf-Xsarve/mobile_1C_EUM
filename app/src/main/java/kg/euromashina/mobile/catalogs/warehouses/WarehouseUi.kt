package kg.euromashina.mobile.catalogs.warehouses

import androidx.compose.runtime.Composable
import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.ReferenceField
import kg.euromashina.mobile.catalogs.WAREHOUSES_ENTITY

/** Shown only when 1C lets the user choose. An untouched field gets its default value from 1C. */
@Composable
fun WarehouseField(id: String, references: Map<String, List<CatalogItem>>, onChange: (String) -> Unit) {
    val warehouses = references[WAREHOUSES_ENTITY].orEmpty()
    ReferenceField("Склад", id, all = warehouses, available = warehouses, "invoice-warehouse", "По умолчанию", onChange)
}
