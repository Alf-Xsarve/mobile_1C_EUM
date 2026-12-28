package kg.euromashina.mobile.common

import java.math.BigDecimal
import java.math.RoundingMode

fun parseDecimal(text: String): BigDecimal? = text.trim().replace(',', '.').toBigDecimalOrNull()

fun BigDecimal.money(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()
