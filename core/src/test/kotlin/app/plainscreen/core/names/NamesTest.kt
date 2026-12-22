package app.plainscreen.core.names

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NamesTest {
    @Test
    fun acceptsRealPackages() {
        listOf("com.google.android.youtube.tv", "org.lineageos.Foo_1", "a.b", "com.a1.b_2").forEach {
            assertTrue(Names.isPackage(it), it)
        }
    }

    @Test
    fun rejectsSingleSegment() = assertFalse(Names.isPackage("android"))

    @Test
    fun rejectsEmpty() = assertFalse(Names.isPackage(""))

    @Test
    fun rejectsLeadingDigit() = assertFalse(Names.isPackage("1a.b"))

    @Test
    fun rejectsTrailingDot() = assertFalse(Names.isPackage("a.b."))

    @Test
    fun rejectsTrailingNewline() = assertFalse(Names.isPackage("a.b\n"))

    @Test
    fun rejectsShellMetacharacters() {
        listOf("a.b;c", "a.b'c", "a.b c", "a.b\$c", "a.b`c").forEach {
            assertFalse(Names.isPackage(it), it)
        }
    }

    @Test
    fun rejectsOverLength() {
        val ok = "a." + "b".repeat(253)
        assertEquals(255, ok.length)
        assertTrue(Names.isPackage(ok))
        val long = "a." + "b".repeat(254)
        assertEquals(256, long.length)
        assertFalse(Names.isPackage(long))
    }

    @Test
    fun componentAcceptsShortAndFull() {
        assertTrue(Names.isComponent("com.a/.B"))
        assertTrue(Names.isComponent("com.a/com.a.B"))
        assertFalse(Names.isComponent("com.a"))
        assertFalse(Names.isComponent("com.a/"))
        assertFalse(Names.isComponent("com.a/.B\n"))
        assertFalse(Names.isComponent("com.a/" + "B".repeat(260)))
    }

    @Test
    fun componentRejectsDollar() = assertFalse(Names.isComponent("com.a/.B\$C"))

    @Test
    fun expandShortForm() {
        assertEquals("com.a/com.a.B", Names.expandComponent("com.a/.B"))
        assertEquals("com.a/com.x.B", Names.expandComponent("com.a/com.x.B"))
        assertFailsWith<IllegalArgumentException> { Names.expandComponent("bad") }
    }

    @Test
    fun packageOfIgnoresClassPart() {
        assertEquals("a.b", Names.packageOf("a.b/.C\$D"))
        assertEquals("a.b", Names.packageOf("a.b/.X;sub"))
        assertEquals("a.b", Names.packageOf("a.b"))
        assertNull(Names.packageOf("x/.Y"))
    }

    @Test
    fun quoteWrapsValidated() {
        assertEquals("'com.a'", Names.quote("com.a"))
        assertEquals("'com.a/.B'", Names.quote("com.a/.B"))
    }

    @Test
    fun quoteThrowsOnInvalidAndEmpty() {
        assertFailsWith<IllegalArgumentException> { Names.quote("") }
        assertFailsWith<IllegalArgumentException> { Names.quote("a.b'; rm -rf /") }
    }

    @Test
    fun sharedUuidIsLowercaseFullMatch() {
        assertTrue(Names.UUID.matches("123e4567-e89b-12d3-a456-426614174000"))
        for (bad in listOf("123E4567-E89B-12D3-A456-426614174000", "1-1-1-1-1", "123e4567-e89b-12d3-a456-426614174000\n",
            " 123e4567-e89b-12d3-a456-426614174000", "123e4567-e89b-12d3-a456-4266141740001", "")) {
            assertFalse(Names.UUID.matches(bad), bad)
        }
    }
}
