package com.claristatus.app.domain

/**
 * Outcome of checking the WhatsApp number typed in the companion send
 * dialog. [MISSING_COUNTRY_CODE] is a warning, not an error: a bare
 * 10-digit number might still be what the user meant, so Send stays
 * enabled and the companion's own number verification is the backstop.
 */
enum class PhoneNumberValidation {
    EMPTY,
    LEADING_ZERO,
    TOO_SHORT,
    TOO_LONG,
    MISSING_COUNTRY_CODE,
    VALID;

    /** True when Send may proceed (valid, or warning-only). */
    val canSend: Boolean
        get() = this == VALID || this == MISSING_COUNTRY_CODE

    /** True for clearly malformed input: inline error, Send disabled. */
    val isMalformed: Boolean
        get() = this == LEADING_ZERO || this == TOO_SHORT || this == TOO_LONG
}

/**
 * Pure validation for the companion dialog's WhatsApp number field, so
 * a malformed number is caught on the phone instead of failing deep in
 * the companion. Bounds follow the international format the companion
 * expects: country code + number, digits only, at most 15 digits.
 */
object PhoneNumberValidator {

    fun validate(rawNumber: String): PhoneNumberValidation {
        val digits = rawNumber.filter { it.isDigit() }
        return when {
            digits.isEmpty() -> PhoneNumberValidation.EMPTY
            digits.startsWith("0") -> PhoneNumberValidation.LEADING_ZERO
            digits.length < 10 -> PhoneNumberValidation.TOO_SHORT
            digits.length > 15 -> PhoneNumberValidation.TOO_LONG
            digits.length == 10 -> PhoneNumberValidation.MISSING_COUNTRY_CODE
            else -> PhoneNumberValidation.VALID
        }
    }
}
