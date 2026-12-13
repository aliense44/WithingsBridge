package pl.local.withingsbridge.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KlInputTest {
    @Test
    fun acceptsExactlyThirtyTwoAsciiCharactersWithoutHexRestriction() {
        listOf(
            "a".repeat(32),
            "s".repeat(32),
            "g".repeat(32),
            "Z".repeat(32),
            ("0123456789abcdef".repeat(2)),
            "!".repeat(32),
        ).forEach { value -> assertTrue(KlInput.isValid(value)) }
    }

    @Test
    fun rejectsLengthsOtherThanThirtyTwo() {
        assertFalse(KlInput.isValid("a".repeat(31)))
        assertFalse(KlInput.isValid("a".repeat(33)))
    }

    @Test
    fun rejectsNonAsciiEvenAtTheExpectedLength() {
        assertFalse(KlInput.isValid("a".repeat(31) + "é"))
    }

    @Test
    fun normalizationTrimsOnlyOuterWhitespaceAndPreservesCaseAndInteriorCharacters() {
        val expected = ("aB9sZ!".repeat(5) + "Q7")
        val input = " \t$expected\n "

        assertEquals(expected, KlInput.normalize(input))
        assertTrue(KlInput.isValid(input))
        assertEquals("a b" + "c".repeat(29), KlInput.normalize("a b" + "c".repeat(29)))
    }
}
