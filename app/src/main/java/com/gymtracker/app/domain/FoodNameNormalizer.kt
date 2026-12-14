package com.gymtracker.app.domain

import java.util.Locale

private val UK_LOCALE: Locale = Locale.forLanguageTag("uk")
private val MULTI_WHITESPACE_REGEX = Regex("\\s+")
private val TRAILING_STRAY_PUNCT_REGEX = Regex("""[\s.,;:!?/\\\-–—]+$""")

/**
 * Pure-Kotlin food name normalizer:
 * - trims leading/trailing whitespace and newlines,
 * - collapses consecutive whitespace into a single space,
 * - strips stray trailing punctuation while preserving valid closing symbols (`)`, `»`, `%`),
 * - capitalizes the first alphabetic character using Ukrainian locale without lowercasing
 *   the rest of the string (preserving acronyms and brands like `KFC`, `ON`, `Prostar`, `Quark`,
 *   `Philadelphia`, `Kronenbourg`).
 */
fun normalizeFoodName(raw: String): String {
    val collapsed = MULTI_WHITESPACE_REGEX.replace(raw.trim(), " ")
    val stripped = TRAILING_STRAY_PUNCT_REGEX.replace(collapsed, "").trim()
    if (stripped.isEmpty()) return ""

    val firstLetterIndex = stripped.indexOfFirst { it.isLetter() }
    if (firstLetterIndex < 0) return stripped

    val ch = stripped[firstLetterIndex]
    if (!ch.isLowerCase()) return stripped

    val capitalized = ch.titlecase(UK_LOCALE)
    return buildString(stripped.length + capitalized.length - 1) {
        append(stripped, 0, firstLetterIndex)
        append(capitalized)
        append(stripped, firstLetterIndex + 1, stripped.length)
    }
}

/**
 * Case-insensitive normalized lookup key for deduplicating food names across the personal catalog.
 */
fun normalizedFoodKey(raw: String): String =
    normalizeFoodName(raw).lowercase(UK_LOCALE)
