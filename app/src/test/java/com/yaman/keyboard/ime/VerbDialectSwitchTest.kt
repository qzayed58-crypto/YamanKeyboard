package com.yaman.keyboard.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every dialect settings switch controls all of its verb functions. */
class VerbDialectSwitchTest {
    private fun candidates(typed: String, vararg dialects: String): List<String> =
        VerbSuggestions.suggestVerbCandidates(typed, 7, dialects.toSet())

    private fun assertSwitch(typed: String, form: String, dialect: String) {
        assertTrue(
            "$form should appear with $dialect on: ${candidates(typed, dialect)}",
            candidates(typed, dialect).contains(form),
        )
        assertFalse(
            "$form should be hidden with $dialect off: ${candidates(typed)}",
            candidates(typed).contains(form),
        )
    }

    @Test fun yemeniSwitchControlsShaBaAinAndNegations() {
        assertSwitch("شايكت", "شايكتب", "yemen")
        assertSwitch("بايكت", "بايكتب", "yemen")
        assertSwitch("عيكت", "عيكتب", "yemen")
        assertSwitch("مايكت", "مايكتبش", "yemen")
        assertSwitch("مايكتب", "مايكتب", "yemen")
    }

    @Test fun maghrebSwitchControlsKafAndGhain() {
        assertSwitch("كيكت", "كيكتب", "maghreb")
        assertSwitch("غيكت", "غيكتب", "maghreb")
    }

    @Test fun egyptSwitchControlsHaAndEgyptianNegation() {
        assertSwitch("هيكت", "هيكتب", "egypt")
        assertSwitch("مبيكت", "مبيكتبش", "egypt")
    }

    @Test fun gulfSwitchControlsHa() {
        assertSwitch("حيكت", "حيكتب", "gulf")
    }

    @Test fun iraqSwitchControlsDa() {
        assertSwitch("دايكت", "دايكتب", "iraq")
    }

    @Test fun levantSwitchControlsPalestinianShin() {
        assertSwitch("بكت", "بكتبش", "levant")
    }

    @Test fun fushaSwitchControlsSeen() {
        assertSwitch("سيكت", "سيكتب", "fusha")
    }

    @Test fun generalBaStaysAlwaysOn() {
        assertTrue(candidates("بيكت").contains("بيكتب"))
        assertTrue(candidates("بكت").contains("بكتب"))
    }

    @Test fun maShinPresentIsSplitAndPastIsShared() {
        // مايكتبش is Yemeni: not shown to Egyptian-only.
        assertFalse(candidates("مايكت", "egypt").contains("مايكتبش"))
        // مبيكتبش is Egyptian: not shown to Yemeni-only.
        assertFalse(candidates("مبيكت", "yemen").contains("مبيكتبش"))
        // ماكتبش past is shared: shown with either switch, hidden with neither.
        assertTrue(candidates("ماكت", "yemen").contains("ماكتبش"))
        assertTrue(candidates("ماكت", "egypt").contains("ماكتبش"))
        assertFalse(candidates("ماكت").contains("ماكتبش"))
        // Yemeni ما alone does not leak to Egyptian-only.
        assertFalse(candidates("مايكتب", "egypt").contains("مايكتب"))
    }
}
