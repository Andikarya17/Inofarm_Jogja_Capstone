package com.inofarm.jogja.feature

import org.junit.Assert.assertEquals
import org.junit.Test

/** A form section's edge and header say whether it is complete, has a problem, or is untouched (mockup 29 Nov 2026). */
class FormSectionStatusTest {
    @Test fun anErrorUnderTheSectionKeyIsAProblem() =
        assertEquals(FormSectionStatus.Problem, sectionStatus(listOf("ec"), mapOf("ec_before" to "Isi EC"), complete = true))

    @Test fun aCompleteSectionWithoutErrorsIsComplete() =
        assertEquals(FormSectionStatus.Complete, sectionStatus(listOf("ec"), emptyMap(), complete = true))

    @Test fun anUnfinishedSectionWithoutErrorsIsIdle() =
        assertEquals(FormSectionStatus.Idle, sectionStatus(listOf("ec"), emptyMap(), complete = false))

    @Test fun errorsOfOtherSectionsDoNotCount() =
        assertEquals(FormSectionStatus.Complete, sectionStatus(listOf("ec"), mapOf("spray" to "Pilih bahan"), complete = true))

    @Test fun completeReadsLengkap() = assertEquals("Lengkap", sectionStatusLabel(FormSectionStatus.Complete, "Wajib"))

    @Test fun problemReadsPerluDiperbaiki() = assertEquals("Perlu diperbaiki", sectionStatusLabel(FormSectionStatus.Problem, "Wajib"))

    @Test fun idleKeepsTheSectionsOwnWord() = assertEquals("Opsional", sectionStatusLabel(FormSectionStatus.Idle, "Opsional"))
}
