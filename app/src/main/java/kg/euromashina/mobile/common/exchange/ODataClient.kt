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
        if (anonymous.status in 200..299) error("Публикация разрешает доступ без проверки пользователя. Отключите вход с фиксированной учётной записью в настройках публикации 1С")
        if (anonymous.status != 401 && anonymous.status != 403) throw ODataException(anonymous.status)
        JSONObject(get(probe)).getJSONArray("value")
        return schema
    }

    internal fun pagedRows(entity: String, select: List<String>, filter: String, order: String): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        var skip = 0
        var next: String? = null
        val visited = mutableSetOf<URI>()
        while (true) {
            val parameters = mapOf("\$format" to "json", "\$select" to select.joinToString(","), "\$filter" to filter, "\$orderby" to order, "\$top" to "200", "\$skip" to skip.toString()).filterValues { it.isNotBlank() }
            val query = parameters.entries.joinToString("&") { "${it.key}=${encode(it.value)}" }
            val path = next ?: "${encode(entity)}?$query"
            check(visited.add(target(path))) { "Сервер повторяет страницу $entity" }
            val page = JSONObject(get(path))
            val rows = page.getJSONArray("value")
            for (i in 0 until rows.length()) result += rows.getJSONObject(i)
            check(result.size <= 100_000) { "Слишком много записей $entity" }
            next = listOf("odata.nextLink","@odata.nextLink").firstNotNullOfOrNull { page.optString(it).takeUnless { value -> value.isBlank() || value == "null" } }
            if (next == null && rows.length() < 200) return result
            skip += rows.length()
        }
    }

    fun record(collection: String, id: String, schema: ODataSchema = metadata()): JSONObject {
        require(collection in schema.fields && GUID.matches(id)) { "Некорректная ссылка на элемент" }
        val rows = readRows(collection, mapOf("\$top" to "1", "\$filter" to "Ref_Key eq guid'$id'"))
        if (rows.length() == 0) error("Элемент удалён или недоступен текущему пользователю")
        check(rows.getJSONObject(0).optString("Ref_Key").equals(id, ignoreCase = true)) { "Сервер вернул другой элемент справочника" }
        return rows.getJSONObject(0)
    }

    fun labels(collection: String, ids: List<String>, schema: ODataSchema = metadata()): Map<String, String> {
        require(collection in schema.fields && ids.size <= 20 && ids.all { GUID.matches(it) }) { "Некорректные ссылки" }
        if (ids.isEmpty()) return emptyMap()
        val select = listOf("Ref_Key", "Description", "Наименование", "НаименованиеПолное", "Presentation", "Number", "Date", "Code").filter { it in schema.fields.getValue(collection) }
        val rows = readRows(collection, mapOf("\$top" to ids.size.toString(), "\$select" to select.joinToString(","),
            "\$filter" to ids.joinToString(" or ") { "Ref_Key eq guid'$it'" }))
        return buildMap {
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                val label = listOf("Description", "Наименование", "НаименованиеПолное", "Presentation").firstNotNullOfOrNull {
                    row.optString(it).takeIf { value -> !row.isNull(it) && value.isNotBlank() }
                } ?: row.optString("Number").takeIf { it.isNotBlank() }?.let { "№ $it · ${row.optString("Date").take(10)}" }
                    ?: row.optString("Code").takeIf { it.isNotBlank() }?.let { "Код $it" }
                if (label != null) put(row.getString("Ref_Key"), label)
            }
        }
    }

    internal fun readRows(collection: String, parameters: Map<String, String>): org.json.JSONArray {
        val query = (mapOf("\$format" to "json") + parameters).entries.joinToString("&") { "${it.key}=${encode(it.value)}" }
        return JSONObject(get("${encode(collection)}?$query")).getJSONArray("value")
    }

    fun create(collection: String, payload: JSONObject): JSONObject {
        val response = transport.post(target("${encode(collection)}?\$format=json"), authorization, payload.toString())
        if (response.status !in 200..299) {
            val detail = runCatching { JSONObject(response.body).optJSONObject("odata.error")?.optJSONObject("message")?.optString("value").orEmpty() }.getOrDefault("")
            throw ODataException(response.status, detail)
        }
        return JSONObject(response.body)
    }

    /** HTTP service of the mobile settings extension, called as the signed-in user. */
    internal fun service(path: String): ODataResponse = transport.get(serviceTarget(path), authorization, "application/json")

    /** Shows whether the service lets a caller in without credentials. */
    internal fun serviceStatusWithoutUser(path: String): Int = transport.get(serviceTarget(path), null, "application/json").status

    internal fun serviceFile(path: String): BinaryResponse = transport.getBytes(serviceTarget(path), authorization)

    private fun serviceTarget(path: String) = URI(base.toASCIIString().removeSuffix("odata/standard.odata/") + "hs/mobile-settings/" + path)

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
        val GUID = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        fun normalizeUrl(text: String, allowDevelopmentHttp: Boolean = false): URI {
            val input = URI(text.trim().trimEnd('/').removeSuffix("/\$metadata"))
            // Debug builds only: publications without HTTPS come from the QR code, so their addresses are not known in advance.
            val developmentHttp = allowDevelopmentHttp && input.scheme == "http"
            require((input.scheme == "https" || developmentHttp) && !input.host.isNullOrBlank() && input.userInfo == null &&
                input.query == null && input.fragment == null) {
                "Укажите HTTPS-адрес без логина, пароля и параметров. В тестовой сборке также доступен адрес HTTP"
            }
            require(!input.path.orEmpty().contains("..")) { "Некорректный путь публикации" }
            val url = URI(input.scheme, null, input.host.lowercase(java.util.Locale.ROOT),
                if (input.port == if (input.scheme == "https") 443 else 80) -1 else input.port, input.path, null, null).toASCIIString()
            return URI(if (input.path.endsWith("/odata/standard.odata")) "$url/" else "$url/odata/standard.odata/")
        }
        internal fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
