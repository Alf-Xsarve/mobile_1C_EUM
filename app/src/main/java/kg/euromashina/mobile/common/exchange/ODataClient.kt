package kg.euromashina.mobile.common.exchange

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import kg.euromashina.mobile.common.connection.AccountIdentity
import kg.euromashina.mobile.common.connection.ConnectionSettings
import org.json.JSONArray
import org.json.JSONObject

/** Session credentials are kept in memory. No automatic document POST retries. */
class ODataClient(
    settings: ConnectionSettings,
    password: String,
    allowDevelopmentHttp: Boolean = false,
    private val transport: ODataTransport = UrlConnectionTransport(),
) {
    val identity = AccountIdentity.create(settings, allowDevelopmentHttp)
    private val base = URI(identity.publication)
    private val authorization = "Basic " + Base64.getEncoder().encodeToString(
        "${identity.username}:$password".toByteArray(StandardCharsets.UTF_8),
    )
    private var cachedSchema: ODataSchema? = null

    fun metadata(refresh: Boolean = false): ODataSchema {
        if (!refresh) cachedSchema?.let { return it }
        return ODataSchema.parse(get("\$metadata", "application/xml")).also { cachedSchema = it }
    }

    fun authenticate(): ODataSchema {
        val schema = metadata(refresh = true)
        val entity = "Catalog_Номенклатура"
        require(entity in schema.fields) { "В OData не опубликована номенклатура. Настройте состав интерфейса" }
        val probe = "${encode(entity)}?\$format=json&\$top=0"
        // Public metadata alone does not prove that 1C checked this user's credentials.
        val anonymous = transport.get(target(probe), null, "application/json")
        if (anonymous.status in 200..299) error(
            "Публикация разрешает доступ без проверки пользователя. " +
                "Отключите вход с фиксированной учётной записью в настройках публикации 1С",
        )
        if (anonymous.status != 401 && anonymous.status != 403) throw ODataException(anonymous.status)
        JSONObject(get(probe)).getJSONArray("value")
        return schema
    }

    /**
     * Reads a list page by page until the server has no more rows.
     * [parameters] are built for the number of rows already read; [title] names the list in an error.
     */
    internal fun readPages(entity: String, title: String, parameters: (Int) -> Map<String, String>, onPage: (List<JSONObject>) -> Unit) {
        val visited = mutableSetOf<URI>()
        var skip = 0
        var next: String? = null
        while (true) {
            val path = next ?: listPath(entity, parameters(skip))
            check(visited.add(target(path))) { "Сервер повторяет страницу $title" }
            val page = JSONObject(get(path))
            val rows = page.getJSONArray("value").objects()
            onPage(rows)
            next = nextPage(page)
            if (next == null && rows.size < PAGE_SIZE) return
            skip += rows.size
            check(skip <= MAX_ROWS) { "Превышен предел загрузки справочника" }
        }
    }

    private fun nextPage(page: JSONObject): String? = listOf("odata.nextLink", "@odata.nextLink").firstNotNullOfOrNull { key ->
        page.optString(key).takeUnless { it.isBlank() || it == "null" }
    }

    internal fun pagedRows(entity: String, select: List<String>, filter: String, order: String): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        readPages(entity, title = entity, parameters = { skip ->
            mapOf(
                "\$format" to "json",
                "\$select" to select.joinToString(","),
                "\$filter" to filter,
                "\$orderby" to order,
                "\$top" to "$PAGE_SIZE",
                "\$skip" to "$skip",
            ).filterValues { it.isNotBlank() }
        }) { rows ->
            result += rows
            check(result.size <= MAX_ROWS) { "Слишком много записей $entity" }
        }
        return result
    }

    fun record(collection: String, id: String, schema: ODataSchema = metadata()): JSONObject {
        require(collection in schema.fields && GUID.matches(id)) { "Некорректная ссылка на элемент" }
        val row = readRows(collection, mapOf("\$top" to "1", "\$filter" to "Ref_Key eq guid'$id'")).firstOrNull()
            ?: error("Элемент удалён или недоступен текущему пользователю")
        check(row.optString("Ref_Key").equals(id, ignoreCase = true)) { "Сервер вернул другой элемент справочника" }
        return row
    }

    fun labels(collection: String, ids: List<String>, schema: ODataSchema = metadata()): Map<String, String> {
        require(collection in schema.fields && ids.size <= 20 && ids.all { GUID.matches(it) }) { "Некорректные ссылки" }
        if (ids.isEmpty()) return emptyMap()
        val published = schema.fields.getValue(collection)
        val rows = readRows(collection, mapOf(
            "\$top" to ids.size.toString(),
            "\$select" to LABEL_FIELDS.filter { it in published }.joinToString(","),
            "\$filter" to ids.joinToString(" or ") { "Ref_Key eq guid'$it'" },
        ))
        return rows.mapNotNull { row -> label(row)?.let { row.getString("Ref_Key") to it } }.toMap()
    }

    /** A name if there is one, otherwise a number with a date for a document or a code. */
    private fun label(row: JSONObject): String? {
        val name = NAME_FIELDS.firstNotNullOfOrNull { field ->
            row.optString(field).takeIf { !row.isNull(field) && it.isNotBlank() }
        }
        return name
            ?: row.optString("Number").takeIf { it.isNotBlank() }?.let { "№ $it · ${row.optString("Date").take(10)}" }
            ?: row.optString("Code").takeIf { it.isNotBlank() }?.let { "Код $it" }
    }

    internal fun readRows(collection: String, parameters: Map<String, String>): List<JSONObject> =
        JSONObject(get(listPath(collection, mapOf("\$format" to "json") + parameters))).getJSONArray("value").objects()

    private fun listPath(collection: String, parameters: Map<String, String>): String =
        encode(collection) + "?" + parameters.entries.joinToString("&") { "${it.key}=${encode(it.value)}" }

    fun create(collection: String, payload: JSONObject): JSONObject {
        val response = transport.post(target("${encode(collection)}?\$format=json"), authorization, payload.toString())
        if (response.status !in 200..299) throw ODataException(response.status, errorDetail(response.body))
        return JSONObject(response.body)
    }

    private fun errorDetail(body: String): String = runCatching {
        JSONObject(body).optJSONObject("odata.error")?.optJSONObject("message")?.optString("value").orEmpty()
    }.getOrDefault("")

    /** HTTP service of the mobile settings extension, called as the signed-in user. */
    internal fun service(path: String): ODataResponse =
        transport.get(serviceTarget(path), authorization, "application/json")

    /** Shows whether the service lets a caller in without credentials. */
    internal fun serviceStatusWithoutUser(path: String): Int =
        transport.get(serviceTarget(path), null, "application/json").status

    internal fun serviceFile(path: String): BinaryResponse = transport.getBytes(serviceTarget(path), authorization)

    private fun serviceTarget(path: String) =
        URI(base.toASCIIString().removeSuffix("odata/standard.odata/") + "hs/mobile-settings/" + path)

    internal fun target(path: String): URI = base.resolve(path).normalize().also { target ->
        require(target.scheme == base.scheme && target.host == base.host && target.port == base.port &&
            target.rawPath.startsWith(base.rawPath) && target.path.startsWith(base.path) &&
            !target.path.contains("..") && target.userInfo == null && target.fragment == null) {
            "Сервер вернул ссылку за пределами публикации OData"
        }
    }

    internal fun get(path: String, accept: String = "application/json"): String {
        val response = transport.get(target(path), authorization, accept)
        if (response.status !in 200..299) throw ODataException(response.status)
        return response.body
    }

    companion object {
        /** A shorter page without a link to the next one is the last. */
        const val PAGE_SIZE = 200
        const val MAX_ROWS = 100_000
        val GUID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        private val NAME_FIELDS = listOf("Description", "Наименование", "НаименованиеПолное", "Presentation")
        private val LABEL_FIELDS = listOf("Ref_Key") + NAME_FIELDS + listOf("Number", "Date", "Code")

        fun normalizeUrl(text: String, allowDevelopmentHttp: Boolean = false): URI {
            val input = URI(text.trim().trimEnd('/').removeSuffix("/\$metadata"))
            // Debug builds only: publications without HTTPS come from the QR code, so their addresses are not known in advance.
            val developmentHttp = allowDevelopmentHttp && input.scheme == "http"
            require((input.scheme == "https" || developmentHttp) && !input.host.isNullOrBlank() && input.userInfo == null &&
                input.query == null && input.fragment == null) {
                "Укажите HTTPS-адрес без логина, пароля и параметров. В тестовой сборке также доступен адрес HTTP"
            }
            require(!input.path.orEmpty().contains("..")) { "Некорректный путь публикации" }
            val defaultPort = if (input.scheme == "https") 443 else 80
            val port = if (input.port == defaultPort) -1 else input.port
            val url = URI(input.scheme, null, input.host.lowercase(Locale.ROOT), port, input.path, null, null).toASCIIString()
            return URI(if (input.path.endsWith("/odata/standard.odata")) "$url/" else "$url/odata/standard.odata/")
        }

        internal fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
