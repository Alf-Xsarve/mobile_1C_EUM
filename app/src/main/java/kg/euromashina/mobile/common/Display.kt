package kg.euromashina.mobile.common

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Formats for the screen only. Stored data and 1C keep their own: see money().

private val symbols = DecimalFormatSymbols(Locale.ROOT).apply { decimalSeparator = ','; groupingSeparator = '\u00A0' }

fun BigDecimal.displayAmount(): String = DecimalFormat("#,##0.00", symbols).format(setScale(2, RoundingMode.HALF_UP))

fun BigDecimal.displayMoney(): String = "${displayAmount()}\u00A0сом"

fun BigDecimal.displayQuantity(): String = DecimalFormat("#,##0.######", symbols).format(this)

/** 2026-12-28 or 2026-12-28T10:00:00 as 28.12.2026. */
fun displayDate(date: String): String = runCatching {
    LocalDate.parse(date.take(10)).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
}.getOrDefault(date.take(10))
