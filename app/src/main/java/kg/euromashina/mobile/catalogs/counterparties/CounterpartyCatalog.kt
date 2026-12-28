package kg.euromashina.mobile.catalogs.counterparties

import kg.euromashina.mobile.catalogs.CatalogItem
import kg.euromashina.mobile.catalogs.CatalogKind
import kg.euromashina.mobile.catalogs.folderCatalog
import kg.euromashina.mobile.catalogs.folderTree
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataSchema

/** Buyers and all descendants; unrelated and orphaned records never enter the picker. */
fun buyersCatalog(entries: List<CatalogItem>): List<CatalogItem> = folderCatalog(entries, "Покупатели")

fun ODataClient.buyers(schema: ODataSchema, onProgress: (Int) -> Unit = {}): List<CatalogItem> = folderTree(CatalogKind.CUSTOMERS.entity, "Покупатели", schema, onProgress)
