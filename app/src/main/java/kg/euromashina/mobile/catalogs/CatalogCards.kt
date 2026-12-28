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

private const val LABEL_LIFETIME = 300_000L
private const val MAX_REFERENCES = 100
private const val LABELS_IN_REQUEST = 20

/** Item cards of the catalogs: saved data first, then a fresh record from 1C. */
class CatalogCards(private val session: AppSession) {
    private class ShownRecord(val fields: List<DetailField>, val issues: List<String>)

    fun close() {
        session.mutable.update { it.copy(catalogDetail = null) }
    }

    fun open(kind: CatalogKind, item: CatalogItem) {
        if (session.mutable.value.busy || !session.mutable.value.loggedIn) return
        session.mutable.update { it.copy(catalogDetail = CatalogDetailState(kind, item)) }
        session.perform { load(kind, item) }
    }

    private suspend fun load(kind: CatalogKind, item: CatalogItem) {
        val database = session.database()
        val active = if (session.mutable.value.demoMode) null else session.client()
        val schema = withContext(Dispatchers.IO) { active?.metadata() ?: ODataSchema(emptyMap()) }
        val cached = withContext(Dispatchers.IO) { database.details(kind.entity, item.id) }
        val saved = withContext(Dispatchers.IO) {
            val raw = runCatching { JSONObject(cached?.rawJson ?: item.attributesJson) }.getOrDefault(JSONObject())
            presentRecord(raw, kind, schema, database, active = null)
        }
        val preview = CatalogDetailState(
            kind,
            item,
            saved.fields,
            loading = active != null,
            updatedAt = cached?.updatedAt ?: 0,
            issues = saved.issues,
        )
        publish(item, preview)
        if (active == null) return
        try {
            publish(item, withContext(Dispatchers.IO) { refresh(kind, item, schema, database, active) })
        } catch (error: Exception) {
            if (error is CancellationException || (error is ODataException && error.status == 401)) throw error
            val message = "Не удалось обновить карточку. Показаны сохранённые данные. ${readableError(error)}"
            publish(item, preview.copy(loading = false, error = message))
        }
    }

    private fun refresh(
        kind: CatalogKind,
        item: CatalogItem,
        schema: ODataSchema,
        database: LocalStore,
        active: ODataClient,
    ): CatalogDetailState {
        val raw = active.record(kind.entity, item.id, schema)
        database.saveDetails(kind.entity, item.id, raw.toString())
        val shown = presentRecord(raw, kind, schema, database, active)
        return CatalogDetailState(
            kind,
            CatalogItem.fromOData(raw),
            shown.fields,
            loading = false,
            cached = false,
            updatedAt = System.currentTimeMillis(),
            issues = shown.issues,
        )
    }

    /** Shows [detail] unless the user has closed the card of the [requested] item or opened another one meanwhile. */
    private fun publish(requested: CatalogItem, detail: CatalogDetailState) {
        val state = session.mutable.value
        val opened = state.catalogDetail ?: return
        if (opened.kind != detail.kind || opened.item.id != requested.id) return
        val entries = if (detail.kind == CatalogKind.PRODUCTS) state.products else state.customers
        val group =
            if (detail.item.parentId.isBlank()) "Корень справочника"
            else entries.firstOrNull { it.id == detail.item.parentId }?.name ?: "Группа недоступна"
        session.mutable.update { it.copy(catalogDetail = detail.copy(groupName = group)) }
    }

    /** Fields of a record with names instead of references. Without [active] only the names saved on the phone are used. */
    private fun presentRecord(
        raw: JSONObject,
        kind: CatalogKind,
        schema: ODataSchema,
        database: LocalStore,
        active: ODataClient?,
    ): ShownRecord {
        val outline = CatalogPresentation.outline(raw, kind.entity, schema)
        val references = CatalogPresentation.references(outline)
        val labels = mutableMapOf<ReferenceKey, String>()
        val issues = mutableSetOf<String>()
        val outdated = references.take(MAX_REFERENCES).filterNot { readSavedLabel(it, database, labels) }
        if (active != null) loadLabels(outdated, active, schema, database, labels, issues)
        if (references.any { it !in labels }) {
            issues += "Некоторые названия связанных объектов ещё не загружены или недоступны."
        }
        return ShownRecord(CatalogPresentation.resolve(outline, labels), issues.toList())
    }

    /** Adds the saved name to [labels]. False if there is none or it is time to ask 1C again. */
    private fun readSavedLabel(
        reference: ReferenceKey,
        database: LocalStore,
        labels: MutableMap<ReferenceKey, String>,
    ): Boolean {
        val catalogName = database.catalogName(reference.collection, reference.id)
        if (catalogName != null) {
            labels[reference] = catalogName
            return true
        }
        val saved = database.label(reference.collection, reference.id) ?: return false
        labels[reference] = saved.label
        return System.currentTimeMillis() - saved.updatedAt < LABEL_LIFETIME
    }

    private fun loadLabels(
        references: List<ReferenceKey>,
        active: ODataClient,
        schema: ODataSchema,
        database: LocalStore,
        labels: MutableMap<ReferenceKey, String>,
        issues: MutableSet<String>,
    ) {
        references.groupBy { it.collection }.forEach { (collection, keys) ->
            keys.chunked(LABELS_IN_REQUEST).forEach { batch ->
                try {
                    val loaded = active.labels(collection, batch.map { it.id }, schema).mapKeys { it.key.lowercase(Locale.ROOT) }
                    database.saveLabels(collection, loaded)
                    loaded.forEach { (id, label) -> labels[ReferenceKey(collection, id)] = label }
                } catch (error: Exception) {
                    if (error is ODataException && error.status == 401) throw error
                    issues += "Часть связанных данных недоступна. Проверьте подключение и права в 1С."
                }
            }
        }
    }
}
