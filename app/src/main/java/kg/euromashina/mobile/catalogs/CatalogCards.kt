package kg.euromashina.mobile.catalogs

import java.util.Locale
import kg.euromashina.mobile.common.connection.AppSession
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataException
import kg.euromashina.mobile.common.exchange.ODataSchema
import kg.euromashina.mobile.common.exchange.readableError
import kg.euromashina.mobile.common.storage.LocalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Item cards of the catalogs: saved data first, then a fresh record from 1C. */
class CatalogCards(private val session: AppSession) {
    fun close() { session.mutable.update { it.copy(catalogDetail = null) } }

    fun open(kind: CatalogKind, item: CatalogItem) {
        if (session.mutable.value.busy || !session.mutable.value.loggedIn) return
        session.mutable.update { it.copy(catalogDetail = CatalogDetailState(kind, item)) }
        session.perform {
            val database = session.database()
            val demo = session.mutable.value.demoMode
            val active = if (demo) null else session.client()
            fun publish(detail: CatalogDetailState) {
                if (session.mutable.value.catalogDetail?.let { it.kind == kind && it.item.id == item.id } == true) {
                    val entries = if (kind == CatalogKind.PRODUCTS) session.mutable.value.products else session.mutable.value.customers
                    val group = if (detail.item.parentId.isBlank()) "Корень справочника" else
                        entries.firstOrNull { it.id == detail.item.parentId }?.name ?: "Группа недоступна"
                    session.mutable.update { it.copy(catalogDetail = detail.copy(groupName = group)) }
                }
            }
            val schema = withContext(Dispatchers.IO) { active?.metadata() ?: ODataSchema(emptyMap()) }
            val cached = withContext(Dispatchers.IO) { database.details(kind.entity, item.id) }
            val preview = runCatching { JSONObject(cached?.rawJson ?: item.attributesJson) }.getOrDefault(JSONObject())
            val initial = withContext(Dispatchers.IO) { presentRecord(preview, kind, schema, database, null) }
            publish(CatalogDetailState(kind, item, initial.first, loading = !demo, updatedAt = cached?.updatedAt ?: 0, issues = initial.second))
            if (demo) return@perform
            try {
                val detail = withContext(Dispatchers.IO) {
                    val raw = checkNotNull(active).record(kind.entity, item.id, schema)
                    database.saveDetails(kind.entity, item.id, raw.toString())
                    val shown = presentRecord(raw, kind, schema, database, active)
                    CatalogDetailState(kind, CatalogItem.fromOData(raw), shown.first, loading = false, cached = false,
                        updatedAt = System.currentTimeMillis(), issues = shown.second)
                }
                publish(detail)
            } catch (error: Exception) {
                if (error is CancellationException || (error is ODataException && error.status == 401)) throw error
                publish(CatalogDetailState(kind, item, initial.first, loading = false, updatedAt = cached?.updatedAt ?: 0,
                    error = "Не удалось обновить карточку. Показаны сохранённые данные. ${readableError(error)}", issues = initial.second))
            }
        }
    }

    private fun presentRecord(raw: JSONObject, kind: CatalogKind, schema: ODataSchema, database: LocalStore, active: ODataClient?): Pair<List<DetailField>, List<String>> {
        val outline = CatalogPresentation.outline(raw, kind.entity, schema)
        val references = CatalogPresentation.references(outline)
        val labels = mutableMapOf<ReferenceKey, String>()
        val pending = mutableListOf<ReferenceKey>()
        val issues = mutableSetOf<String>()
        references.take(100).forEach { reference ->
            val local = database.catalogName(reference.collection, reference.id)
            val cached = if (local == null) database.label(reference.collection, reference.id) else null
            if (local != null) labels[reference] = local
            else {
                if (cached != null) labels[reference] = cached.label
                if (active != null && (cached == null || System.currentTimeMillis() - cached.updatedAt >= 300_000)) pending += reference
            }
        }
        pending.groupBy { it.collection }.forEach { (collection, keys) ->
            keys.chunked(20).forEach { batch ->
                try {
                    val loaded = checkNotNull(active).labels(collection, batch.map { it.id }, schema).mapKeys { it.key.lowercase(java.util.Locale.ROOT) }
                    database.saveLabels(collection, loaded)
                    loaded.forEach { (id, label) -> labels[ReferenceKey(collection, id)] = label }
                } catch (error: Exception) {
                    if (error is ODataException && error.status == 401) throw error
                    issues += "Часть связанных данных недоступна. Проверьте подключение и права в 1С."
                }
            }
        }
        if (references.any { it !in labels }) issues += "Некоторые названия связанных объектов ещё не загружены или недоступны."
        return CatalogPresentation.resolve(outline, labels) to issues.toList()
    }
}
