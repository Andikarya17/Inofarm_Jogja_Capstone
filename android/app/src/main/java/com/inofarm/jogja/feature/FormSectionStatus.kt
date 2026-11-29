package com.inofarm.jogja.feature

/**
 * Where a form section stands: its card edge and the word in its header follow this (mockup 29 Nov 2026).
 * The word is always written out, so colour is never the only sign.
 */
internal enum class FormSectionStatus { Idle, Complete, Problem }

/**
 * [FormSectionStatus.Problem] when an error key equals or starts with one of the section's [keys]; otherwise
 * [FormSectionStatus.Complete] when the form says the section is [complete]; otherwise [FormSectionStatus.Idle].
 */
internal fun sectionStatus(keys: List<String>, errors: Map<String, String>, complete: Boolean): FormSectionStatus = when {
    errors.keys.any { error -> keys.any { key -> error == key || error.startsWith(key) } } -> FormSectionStatus.Problem
    complete -> FormSectionStatus.Complete
    else -> FormSectionStatus.Idle
}

/** The header word: "Lengkap", "Perlu diperbaiki", or the section's own [idle] word ("Wajib", "Opsional", "Belum diisi"). */
internal fun sectionStatusLabel(status: FormSectionStatus, idle: String): String = when (status) {
    FormSectionStatus.Complete -> "Lengkap"
    FormSectionStatus.Problem -> "Perlu diperbaiki"
    FormSectionStatus.Idle -> idle
}
