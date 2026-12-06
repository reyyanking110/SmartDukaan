package com.smartdukaan.pos
import org.junit.Assert.*
import org.junit.Test
class MoneyTest {
 @Test fun halfCentTaxRoundsUpLikeServer(){assertEquals("0.01",Money.line("0.05","1","0.00","10").tax.toPlainString())}
 @Test fun totalsMatchSpringAndWeb(){val line=Money.line("99.95","1.125","5.00","17");assertEquals("112.44",line.subtotal.toPlainString());assertEquals("18.26",line.tax.toPlainString());assertEquals("125.70",line.total.toPlainString())}
 @Test(expected=IllegalArgumentException::class)fun rejectsExcessiveDiscount(){Money.line("10","1","11","0")}
 @Test fun printerTextCannotInjectEscapeSequences(){val data=EscPos.receipt("Shop\u001bp\u0000");assertTrue(String(data,Charsets.US_ASCII).contains("Shop?p?"));assertEquals(27,data[0].toInt())}
}
