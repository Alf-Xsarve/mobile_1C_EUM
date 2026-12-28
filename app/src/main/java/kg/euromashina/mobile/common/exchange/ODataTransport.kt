package kg.euromashina.mobile.common.exchange

import java.net.HttpURLConnection
import java.net.URI

data class ODataResponse(val status: Int, val body: String)

class BinaryResponse(val status: Int, val body: ByteArray)

fun interface ODataTransport {
    fun get(target: URI, authorization: String?, accept: String): ODataResponse
    fun post(target: URI, authorization: String, body: String): ODataResponse = error("POST не поддерживается этим транспортом")
    fun getBytes(target: URI, authorization: String): BinaryResponse = error("Загрузка файлов не поддерживается этим транспортом")
}

class UrlConnectionTransport : ODataTransport {
    override fun get(target: URI, authorization: String?, accept: String): ODataResponse = request(target, authorization, accept, null)
    override fun post(target: URI, authorization: String, body: String): ODataResponse = request(target, authorization, "application/json", body)
    override fun getBytes(target: URI, authorization: String): BinaryResponse {
        val connection = target.toURL().openConnection() as HttpURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("Accept", "application/pdf, application/json")
            connection.setRequestProperty("Authorization", authorization)
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = java.io.ByteArrayOutputStream()
            stream?.use { input ->
                val chunk = ByteArray(16_384)
                while (true) {
                    val count = input.read(chunk)
                    if (count < 0) break
                    body.write(chunk, 0, count)
                    check(body.size() <= 20_000_000) { "Файл счёта превышает допустимый размер" }
                }
            }
            BinaryResponse(status, body.toByteArray())
        } finally { connection.disconnect() }
    }
    private fun request(target: URI, authorization: String?, accept: String, payload: String?): ODataResponse {
        val connection = target.toURL().openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = if (payload == null) "GET" else "POST"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", accept)
            connection.setRequestProperty("Cache-Control", "no-store")
            authorization?.let { connection.setRequestProperty("Authorization", it) }
            if (payload != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                val bytes = payload.toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = if (stream != null) stream.bufferedReader(Charsets.UTF_8).use { reader ->
                val text = StringBuilder()
                val chunk = CharArray(8192)
                while (true) {
                    val count = reader.read(chunk)
                    if (count < 0) break
                    text.append(chunk, 0, count)
                    check(text.length <= 20_000_000) { "Ответ сервера превышает допустимый размер" }
                }
                text.toString()
            } else ""
            ODataResponse(status, body)
        } finally { connection.disconnect() }
    }
}
