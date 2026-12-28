package kg.euromashina.mobile.common.exchange

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private const val MAX_DETAIL = 600

class ODataException(val status: Int, detail: String = "") : IOException(
    odataMessage(status) + if (detail.isBlank()) "" else ": ${detail.take(MAX_DETAIL)}",
)

private fun odataMessage(status: Int): String = when (status) {
    401 -> "1С отклонила логин или пароль. Введите учётные данные заново"
    403 -> "У пользователя нет доступа к запрошенным данным OData"
    404 -> "OData или объект не найден. Проверьте публикацию"
    409 -> "Конфликт 1С. Проверьте совпадение версий сервера 1С и веб-модуля Apache"
    in 300..399 -> "Сервер перенаправляет запрос. Укажите конечный адрес публикации"
    else -> "Ошибка ответа 1С: HTTP $status"
}

class MobileSettingsException(val status: Int) : IOException(when (status) {
    401 -> "1С отклонила учётные данные HTTP-сервиса настроек"
    403 -> "Доступ к мобильным настройкам запрещён. Проверьте пользователя, сохранение настроек и роль в 1С"
    404 -> "HTTP-сервис мобильных настроек не найден. Установите расширение 4.1.0 и опубликуйте его HTTP-сервис"
    in 300..399 -> "HTTP-сервис настроек перенаправляет запрос. Проверьте адрес публикации"
    else -> "Не удалось получить мобильные настройки: HTTP $status"
})

/** The user must sign in again: the password is wrong or the access to the app is revoked. */
fun isSignInRejected(error: Exception): Boolean = when (error) {
    is ODataException -> error.status == 401
    is MobileSettingsException -> error.status == 401 || error.status == 403
    else -> false
}

fun readableError(error: Exception): String = when (error) {
    is SSLException -> "Ошибка защищённого соединения. Проверьте HTTPS-сертификат сервера"
    is SocketTimeoutException -> "Сервер не ответил вовремя. Проверьте сеть или VPN"
    is ConnectException -> "Нет соединения с сервером 1С. Проверьте сеть и доступность порта"
    is UnknownHostException -> "Сервер не найден. Проверьте адрес, интернет или VPN"
    else -> error.message ?: "Не удалось выполнить операцию"
}
