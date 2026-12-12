package com.claristatus.app.domain

import com.claristatus.app.ui.components.parseContacts
import org.junit.Assert.assertEquals
import org.junit.Test

class ParseContactsTest {
    @Test fun parsesAndSorts() {
        assertEquals(
            listOf("c2" to "Asha", "c1" to "Bina"),
            parseContacts("c1\tBina\nc2\tAsha")
        )
    }
    @Test fun dropsMalformedAndBlank() {
        assertEquals(emptyList<Pair<String, String>>(), parseContacts("junk\nc1\t\n\tName\n"))
    }
    @Test fun duplicateNamesKeptDistinctHandles() {
        assertEquals(2, parseContacts("c1\tAsha\nc2\tAsha").size)
    }
}
