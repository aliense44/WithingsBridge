package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsRedactorTest {
    @Test
    fun keepsOnlyLastOctet() {
        assertEquals("device **:**:**:**:**:5F ok", DiagnosticsRedactor.redact("device 00:24:E4:12:34:5f ok"))
    }

    @Test
    fun redactsMultipleAndDashForm() {
        val out = DiagnosticsRedactor.redact("a AA-BB-CC-DD-EE-01 b 11:22:33:44:55:66")
        assertFalse(out.contains("AA-BB"))
        assertFalse(out.contains("11:22"))
        assertTrue(out.endsWith("**:**:**:**:**:66"))
    }

    @Test
    fun leavesOrdinaryTextAndSanitizesLines() {
        assertEquals("status=133 retry", DiagnosticsRedactor.redact("status=133 retry"))
        assertEquals("a b", DiagnosticsRedactor.sanitizeLine("a\r\nb", 10))
        assertEquals(3, DiagnosticsRedactor.sanitizeLine("abcdef", 3).length)
    }
}
