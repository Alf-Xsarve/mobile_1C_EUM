package kg.euromashina.mobile.common.exchange

import java.io.IOException

class ODataException(val status: Int, detail: String = "") : IOException((when (status) {
    401 -> "1С отклонила логин или пароль. Введите учётные данные заново"
    403 -> "У пользователя нет доступа к запрошенным данным OData"
    404 -> "OData или объект не найден. Проверьте публикацию"
    409 -> "Конфликт 1С. Проверьте совпадение версий сервера 1С и веб-модуля Apache"
    in 300..399 -> "Сервер перенаправляет запрос. Укажите конечный адрес публикации"
    else -> "Ошибка ответа 1С: HTTP $status"
}) + if (detail.isBlank()) "" else ": ${detail.take(600)}")

class MobileSettingsException(val status: Int) : IOException(when (status) {
    401 -> "1С отклонила учётные данные HTTP-сервиса настроек"
    403 -> "Доступ к мобильным настройкам запрещён. Проверьте пользователя, сохранение настроек и роль в 1С"
    404 -> "HTTP-сервис мобильных настроек не найден. Установите расширение 4.1.0 и опубликуйте его HTTP-сервис"
    in 300..399 -> "HTTP-сервис настроек перенаправляет запрос. Проверьте адрес публикации"
    else -> "Не удалось получить мобильные настройки: HTTP $status"
})

fun isSignInRejected(error: Exception): Boolean =
    (error is ODataException && error.status == 401) || (error is MobileSettingsException && error.status in setOf(401, 403))

fun readableError(error: Exception): String = when (error) {
    is javax.net.ssl.SSLException -> "Ошибка защищённого соединения. Проверьте HTTPS-сертификат сервера"
    is java.net.SocketTimeoutException -> "Сервер не ответил вовремя. Проверьте сеть или VPN"
    is java.net.ConnectException -> "Нет соединения с сервером 1С. Проверьте сеть и доступность порта"
    is java.net.UnknownHostException -> "Сервер не найден. Проверьте адрес, интернет или VPN"
    else -> error.message ?: "Не удалось выполнить операцию"
}
