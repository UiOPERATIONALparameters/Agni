package com.agni.agent.core.security

import java.util.regex.Pattern

/**
 * Redacts obvious PII / sensitive strings before sending screenshots or UI-tree
 * text to a cloud LLM.
 *
 * This is regex-based — fast, no ML, no false-positive guarantees. It catches:
 *   - One-time passwords (OTP): 4–8 digit codes near "code|otp|verification" keywords
 *   - Credit-card numbers (13–19 digit groups)
 *   - Email addresses
 *   - Phone numbers (US + international-ish)
 *   - Long digit runs that look like account numbers
 *
 * For high-security use, prefer local-only mode (block cloud screenshots entirely).
 */
object PiiRedactor {

    private val EMAIL = Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b")
    private val PHONE = Pattern.compile("\\+?\\d[\\d\\s\\-()]{8,}\\d")
    private val CC = Pattern.compile("\\b(?:\\d[ -]*?){13,19}\\b")
    private val OTP_CONTEXT = Pattern.compile(
        "(?i)(?:code|otp|verification|verify|one[- ]time|password|pin)[^\\d]{0,30}(\\d{4,8})\\b"
    )
    private val LONG_DIGITS = Pattern.compile("\\b\\d{8,}\\b")

    /** Replaces detected PII with `[REDACTED]`. */
    fun redact(input: String): String {
        var out = input
        out = EMAIL.matcher(out).replaceAll("[REDACTED-EMAIL]")
        out = CC.matcher(out).replaceAll("[REDACTED-CC]")
        out = PHONE.matcher(out).replaceAll("[REDACTED-PHONE]")
        out = redactOtp(out)
        out = LONG_DIGITS.matcher(out).replaceAll("[REDACTED-NUM]")
        return out
    }

    /** Replace only the captured digit group within OTP_CONTEXT matches. */
    private fun redactOtp(input: String): String {
        val m = OTP_CONTEXT.matcher(input)
        val sb = StringBuffer()
        while (m.find()) {
            val group1 = m.group(1) ?: continue
            val replacement = m.group().replace(group1, "[REDACTED-OTP]")
            // Quote replacement to avoid $ / \ interpretation in appendReplacement.
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(replacement))
        }
        m.appendTail(sb)
        return sb.toString()
    }

    /** True if any redactable pattern matches. Used to warn the user pre-send. */
    fun containsSensitiveData(input: String): Boolean =
        EMAIL.matcher(input).find() ||
        CC.matcher(input).find() ||
        PHONE.matcher(input).find() ||
        OTP_CONTEXT.matcher(input).find() ||
        LONG_DIGITS.matcher(input).find()
}
