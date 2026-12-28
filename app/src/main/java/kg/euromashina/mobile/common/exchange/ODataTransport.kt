package kg.euromashina.mobile.common.exchange

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

private const val CONNECT_TIMEOUT = 15_000
private const val READ_TIMEOUT = 30_000
private const val FILE_READ_TIMEOUT = 60_000
private const val MAX_RESPONSE_SIZE = 20_000_000

data class ODataResponse(val status: Int, val body: String)

class BinaryResponse(val status: Int, val body: ByteArray)

fun interface ODataTransport {
    fun get(target: URI, authorization: String?, accept: String): ODataResponse
    fun post(target: URI, authorization: String, body: String): ODataResponse =
        error("POST не поддерживается этим транспортом")
    fun getBytes(target: URI, authorization: String): BinaryResponse =
        error("Загрузка файлов не поддерживается этим транспортом")
}

class UrlConnectionTransport : ODataTransport {
    override fun get(target: URI, authorization: String?, accept: String): ODataResponse =
        request(target, authorization, accept, null)

    override fun post(target: URI, authorization: String, body: String): ODataResponse =
        request(target, authorization, "application/json", body)

    override fun getBytes(target: URI, authorization: String): BinaryResponse =
        connect(target, authorization, "application/pdf, application/json", FILE_READ_TIMEOUT) { connection ->
            val status = connection.responseCode
            BinaryResponse(status, connection.answer(status)?.use(::readBytes) ?: ByteArray(0))
        }

    private fun request(target: URI, authorization: String?, accept: String, payload: String?): ODataResponse =
        connect(target, authorization, accept, READ_TIMEOUT) { connection ->
            connection.requestMethod = if (payload == null) "GET" else "POST"
            connection.setRequestProperty("Cache-Control", "no-store")
            if (payload != null) connection.sendJson(payload)
            val status = connection.responseCode
            ODataResponse(status, connection.answer(status)?.use(::readText).orEmpty())
        }

    private fun <T> connect(
        target: URI,
        authorization: String?,
        accept: String,
        timeout: Int,
        exchange: (HttpURLConnection) -> T,
    ): T {
        val connection = target.toURL().openConnection() as HttpURLConnection
        return try {
            // The password must not follow a redirect to another address.
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = CONNECT_TIMEOUT
            connection.readTimeout = timeout
            connection.setRequestProperty("Accept", accept)
            authorization?.let { connection.setRequestProperty("Authorization", it) }
            exchange(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun HttpURLConnection.sendJson(payload: String) {
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
        val bytes = payload.toByteArray(Charsets.UTF_8)
        setFixedLengthStreamingMode(bytes.size)
        outputStream.use { it.write(bytes) }
    }

    /** Null when the server refused without a body. */
    private fun HttpURLConnection.answer(status: Int): InputStream? = if (status in 200..299) inputStream else errorStream

    private fun readBytes(input: InputStream): ByteArray {
        val body = ByteArrayOutputStream()
        val chunk = ByteArray(16_384)
        while (true) {
            val count = input.read(chunk)
            if (count < 0) return body.toByteArray()
            body.write(chunk, 0, count)
            check(body.size() <= MAX_RESPONSE_SIZE) { "Файл счёта превышает допустимый размер" }
        }
    }

    private fun readText(input: InputStream): String {
        val reader = input.bufferedReader(Charsets.UTF_8)
        val text = StringBuilder()
        val chunk = CharArray(8192)
        while (true) {
            val count = reader.read(chunk)
            if (count < 0) return text.toString()
            text.append(chunk, 0, count)
            check(text.length <= MAX_RESPONSE_SIZE) { "Ответ сервера превышает допустимый размер" }
        }
    }
}
