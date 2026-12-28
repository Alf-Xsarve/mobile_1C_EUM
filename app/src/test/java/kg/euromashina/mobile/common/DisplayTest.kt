package kg.euromashina.mobile.common

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTest {
    @Test fun screenFormatsDifferFromExchangeFormats() {
        val sum = BigDecimal("1250")
        assertEquals("1\u00A0250,00\u00A0сом", sum.displayMoney())
        assertEquals("1250.00", sum.money())
        assertEquals("0,13", BigDecimal("0.125").displayAmount())
        assertEquals("2,5", BigDecimal("2.500").displayQuantity())
        assertEquals("28.12.2026", displayDate("2026-12-28T10:00:00"))
        assertEquals("нет даты", displayDate("нет даты"))
    }
}
