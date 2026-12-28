package kg.euromashina.mobile.catalogs

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kg.euromashina.mobile.common.exchange.ODataClient
import kg.euromashina.mobile.common.exchange.ODataSchema
import org.json.JSONArray
import org.json.JSONObject

data class ReferenceKey(val collection: String, val id: String)

data class DetailField(
    val key: String,
    val title: String,
    val value: String,
    val children: List<DetailField> = emptyList(),
    val reference: ReferenceKey? = null,
)

/** Produces a separate display tree; GUIDs in the original JSON are never replaced. */
object CatalogPresentation {
    fun outline(raw: JSONObject, collection: String, schema: ODataSchema): List<DetailField> =
        RecordOutline(schema).fields(raw, schema.sets[collection].orEmpty(), depth = 0)

    fun references(fields: List<DetailField>): Set<ReferenceKey> = buildSet {
        fun visit(rows: List<DetailField>) {
            rows.forEach { row ->
                row.reference?.let(::add)
                visit(row.children)
            }
        }
        visit(fields)
    }

    fun resolve(fields: List<DetailField>, labels: Map<ReferenceKey, String>): List<DetailField> = fields.map { field ->
        field.copy(value = field.reference?.let { labels[it] } ?: field.value, children = resolve(field.children, labels))
    }
}

private const val MAX_DEPTH = 20
private const val MAX_NODES = 2000
private const val MAX_FIELDS = 300
private const val MAX_ROWS = 200
private const val MAX_TEXT = 10_000

private val TITLES = mapOf(
    "Description" to "Наименование",
    "Code" to "Код",
    "DeletionMark" to "Пометка удаления",
    "IsFolder" to "Это группа",
    "Parent_Key" to "Группа",
    "LineNumber" to "Номер строки",
    "ЮрФизЛицо" to "Юридическое / физическое лицо",
    "КодПоОКПО" to "Код ОКПО",
    "ИНН" to "ИНН",
    "НаименованиеПолное" to "Полное наименование",
)

private val SERVICE_FIELDS = setOf("Ref_Key", "DataVersion", "Predefined", "PredefinedDataName")

/** They are shown at the top of the card. */
private val HEADER_FIELDS = setOf("Description", "Code", "Parent_Key", "IsFolder")

private val WORD_BORDER = Regex("(?<=[а-яa-z])(?=[А-ЯA-Z])")

/** One record as a tree. The limits protect the phone from a huge or endlessly nested answer. */
private class RecordOutline(private val schema: ODataSchema) {
    private class ShownReference(val text: String, val key: ReferenceKey? = null)

    private var nodes = 0

    fun fields(row: JSONObject, type: String, depth: Int): List<DetailField> {
        if (depth > MAX_DEPTH) return listOf(DetailField("limit", "Вложенные данные", "Достигнут предел вложенности"))
        return row.keys().asSequence()
            .filter { isShown(it, depth) }
            .take(MAX_FIELDS)
            .map { key -> field(row, key, type, depth) }
            .toList()
    }

    private fun isShown(key: String, depth: Int): Boolean =
        key !in SERVICE_FIELDS && !key.endsWith("_Type") && !key.endsWith("____Presentation") &&
            !key.startsWith("odata.") && !key.contains('@') && (depth != 0 || key !in HEADER_FIELDS)

    private fun field(row: JSONObject, key: String, type: String, depth: Int): DetailField {
        nodes++
        val value = row.opt(key)
        val propertyType = schema.propertyType(type, key)
        val children = when {
            nodes > MAX_NODES -> emptyList()
            value is JSONObject -> fields(value, propertyType, depth + 1)
            value is JSONArray -> rows(value, key, propertyType, depth + 1)
            else -> emptyList()
        }
        val title = TITLES[key] ?: key.removeSuffix("_Key").replace(WORD_BORDER, " ")
        if (value is String && isReference(row, key, value)) {
            val shown = reference(row, key, type, id = value)
            return DetailField(key, title, shown.text, children, shown.key)
        }
        val text = when (value) {
            is JSONArray -> "Строк: ${value.length()}"
            is JSONObject -> "Реквизитов: ${children.size}"
            else -> scalar(value, propertyType)
        }
        return DetailField(key, title, text, children)
    }

    private fun rows(values: JSONArray, key: String, type: String, depth: Int): List<DetailField> =
        (0 until minOf(values.length(), MAX_ROWS)).map { index ->
            val title = "Строка ${index + 1}"
            when (val value = values.opt(index)) {
                is JSONObject -> DetailField("$key/$index", title, "", fields(value, type, depth))
                else -> DetailField("$key/$index", title, scalar(value, type))
            }
        }

    private fun isReference(row: JSONObject, key: String, value: String): Boolean =
        ODataClient.GUID.matches(value) && value != EMPTY_REF &&
            (key.endsWith("_Key") || row.has("${key}_Type"))

    private fun reference(row: JSONObject, key: String, type: String, id: String): ShownReference {
        val name = key.removeSuffix("_Key")
        row.text("${name}____Presentation")?.let { return ShownReference(it) }
        val targetType = row.text("${name}_Type")?.let(schema::canonical) ?: schema.referenceType(type, key)
        val collection = targetType?.let(schema::collectionFor)
            ?: return ShownReference("Тип связанного объекта не опубликован")
        return ShownReference("Название пока недоступно", ReferenceKey(collection, id.lowercase(Locale.ROOT)))
    }

    private fun JSONObject.text(key: String): String? = optString(key).takeUnless { it.isBlank() || it == "null" }

    private fun scalar(value: Any?, type: String): String = when {
        value == null || value == JSONObject.NULL || value == "" || value == EMPTY_REF -> "Не указано"
        value is Boolean -> if (value) "Да" else "Нет"
        type == "Edm.DateTime" && value.toString().startsWith("0001-") -> "Не указано"
        type == "Edm.DateTime" -> runCatching {
            LocalDateTime.parse(value.toString().removeSuffix("Z")).format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
        }.getOrDefault(value.toString())
        else -> value.toString().take(MAX_TEXT)
    }
}
