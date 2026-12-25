package com.phoneagent.app.resolver

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactMatchTest {
    private fun check(spoken: String, contacts: List<String>, vararg expected: String) = assertEquals(
        spoken,
        expected.toList(),
        ContactMatch.find(spoken, contacts.mapIndexed { i, name -> ResolvedContact(name, "050-000-00$i$i") })
            .map { it.displayName },
    )

    /** Seen on the phone, 2026-12-25: "call Abba" and "call Emma" found nobody. */
    @Test
    fun aHebrewContactIsFoundByItsSound() {
        val contacts = listOf("מוסך", "חשמלאי", "אבי", "אבא", "אמא", "אמיר")
        check("Abba", contacts, "אבא")
        check("Emma", contacts, "אמא")
    }

    @Test
    fun familyWordsAreTranslated() {
        val contacts = listOf("אבא", "אמא", "סבתא רחל", "סבא")
        check("mom", contacts, "אמא")
        check("Dad", contacts, "אבא")
        check("grandma", contacts, "סבתא רחל")
        check("mom", contacts + "Mom", "Mom")
    }

    @Test
    fun aNameInEnglishComesFirst() = check("Dana", listOf("דנה", "Dana"), "Dana")

    @Test
    fun aWholeNameBeatsAPartOfOne() {
        check("Emma", listOf("אמא של נועה", "אמא", "Emma Tours"), "אמא")
        check("Dana", listOf("דנה כהן", "דנה לוי", "דנה"), "דנה")
        check("Michael", listOf("מיכל", "מיכאל"), "מיכאל")
        check("Dana Levi", listOf("דנה כהן", "דנה לוי", "דנה"), "דנה לוי")
    }

    @Test
    fun severalThatFitAreAllGiven() {
        check("Dana", listOf("דנה כהן", "יוסי", "דנה לוי"), "דנה כהן", "דנה לוי")
        check("Dana", listOf("Dana Cohen", "Dana Levi"), "Dana Cohen", "Dana Levi")
        // A first name before a family name.
        check("Levi", listOf("דנה לוי", "לוי יצחק"), "לוי יצחק", "דנה לוי")
    }

    @Test
    fun signsAroundANameDoNotMatter() {
        check("Emma", listOf("אמא ❤️"), "אמא ❤️")
        check("Abba", listOf("אַבָּא"), "אַבָּא")
        check("Eli Nor", listOf("אלינור"), "אלינור")
    }

    @Test
    fun aSlipInAnEnglishNameStillMatches() = check("Jonathon", listOf("Jonathan", "Dana"), "Jonathan")

    @Test
    fun nobodyFits() = check("Julie bulu", listOf("Voice Mail", "Garage", "רות פרץ"))

    @Test
    fun oneNumberListedTwiceIsOneContact() {
        val twice = listOf(
            ResolvedContact("אבא", "050-123-4567"),
            ResolvedContact("אבא", "+972 50-123-4567"),
            ResolvedContact("אבא", "03-1234567"),
        )
        assertEquals(listOf(twice[0], twice[2]), ContactMatch.find("Abba", twice))
    }
}
