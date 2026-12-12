package dev.kalle.discgolf

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class LanguageTest {
    private val original = Locale.getDefault()

    @After fun reset() {
        Locale.setDefault(original)
        AppLanguage.restore(null)
    }

    @Test fun englishIsDefaultEvenOnSwedishDevicesAndSwitchingPreservesData() {
        Locale.setDefault(Locale.forLanguageTag("sv-SE"))
        AppLanguage.restore(null)
        assertEquals(Locale.UK, AppLanguage.locale)

        val original = CourseCatalog.courses.first { it.id == "uppland-sigtuna" }
        val book = Book(courses = listOf(original))
        val encoded = Codec.encode(book)
        assertEquals("Main", original.displayLayout)
        assertEquals("App permissions", LocationProblem.Permission.action)
        AppLanguage.restore("sv")
        assertEquals("Huvudslingan", original.displayLayout)
        assertEquals("Main", original.copy(bundled = false).displayLayout)
        assertEquals("Appbehörigheter", LocationProblem.Permission.action)
        assertEquals("Banor", tabLabel("Courses"))
        assertTrue(ChatProtocol.callbackPage(true).contains("Tillbaka till appen"))
        assertEquals(encoded, Codec.encode(book))
        AppLanguage.restore("en")
        assertEquals("Main", original.displayLayout)
    }
}
