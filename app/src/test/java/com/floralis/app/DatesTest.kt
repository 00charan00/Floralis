package com.floralis.app

import com.floralis.app.domain.Dates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class DatesTest {
    private fun g(hour: Int, name: String = "Sam") = Dates.greeting(name, LocalTime.of(hour, 0))

    @Test fun greetingFollowsTheTimeOfDay() {
        assertTrue(g(8).startsWith("Good morning, Sam"))
        assertTrue(g(13).startsWith("Good afternoon, Sam"))
        assertTrue(g(19).startsWith("Good evening, Sam"))
        assertTrue(g(23).startsWith("Good night, Sam"))
        assertTrue(g(2).startsWith("Good night, Sam"))
    }

    @Test fun greetingBoundaries() {
        assertTrue(g(5).startsWith("Good morning")); assertTrue(g(4).startsWith("Good night"))
        assertTrue(g(12).startsWith("Good afternoon")); assertTrue(g(11).startsWith("Good morning"))
        assertTrue(g(17).startsWith("Good evening")); assertTrue(g(16).startsWith("Good afternoon"))
        assertTrue(g(22).startsWith("Good night")); assertTrue(g(21).startsWith("Good evening"))
    }

    @Test fun greetingWithoutANameHasNoStrayPunctuation() {
        assertEquals("Good morning 🌸", g(8, ""))
        assertEquals("Good morning 🌸", g(8, "   "))
    }

    @Test fun greetingIsShortEnoughToStayOnOneLine() {
        // "Good afternoon, <name> 🌸" is the longest form; a typical name must stay well under a line.
        assertTrue(g(13, "Charlotte").length < 30)
    }

    @Test fun dayPluralisation() {
        assertEquals("0 days", Dates.days(0))
        assertEquals("1 day", Dates.days(1))
        assertEquals("1 day", Dates.days(-1))
        assertEquals("2 days", Dates.days(2))
        assertEquals("14 days", Dates.days(-14))
    }
}
