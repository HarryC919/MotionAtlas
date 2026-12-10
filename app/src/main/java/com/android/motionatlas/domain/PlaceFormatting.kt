package com.android.motionatlas.domain

import java.util.Locale

/** Administrative components extracted from a reverse-geocoded address. */
internal data class PlaceComponents(
    val locality: String? = null,
    val subLocality: String? = null,
    val subAdminArea: String? = null,
    val adminArea: String? = null,
    val countryName: String? = null,
    val countryCode: String? = null,
)

internal fun normalizeEditablePlace(raw: String): String? = raw.trim().ifEmpty { null }

/**
 * Formats administrative affiliation as a concise label such as
 * "Kunshan, Jiangsu, China" or "Los Angeles, CA, US", omitting street-level details.
 */
internal fun formatPlaceLabel(components: PlaceComponents): String? {
    val countryCode = components.countryCode?.trim()?.uppercase(Locale.ROOT)?.ifEmpty { null }
    val rawLocality = components.locality.cleanPart()
    val rawSubLocality = components.subLocality.cleanPart()
    val rawSubAdmin = components.subAdminArea.cleanPart()
    val rawAdmin = components.adminArea.cleanPart()
    val rawCountry = components.countryName.cleanPart()

    val isChina = countryCode == "CN"
    val isUs = countryCode == "US"

    val admin = when {
        rawAdmin == null -> null
        isUs -> US_STATE_ABBREVIATIONS[rawAdmin.lowercase(Locale.ROOT)] ?: rawAdmin
        isChina -> stripChinaLatinSuffix(rawAdmin)
        else -> rawAdmin
    }

    val city = when {
        isChina -> selectChinaCity(rawLocality, rawSubLocality, rawSubAdmin, admin)
        else -> rawLocality ?: rawSubLocality ?: rawSubAdmin
    }

    val country = when {
        isUs -> "US"
        isChina && rawCountry != null && rawCountry.equals("People's Republic of China", ignoreCase = true) -> "China"
        rawCountry != null -> rawCountry
        else -> countryCode
    }

    val parts = ArrayList<String>(3)
    for (candidate in listOf(city, admin, country)) {
        val value = candidate?.trim()?.ifEmpty { null } ?: continue
        if (parts.none { it.equals(value, ignoreCase = true) }) {
            parts.add(value)
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

private fun selectChinaCity(
    rawLocality: String?,
    rawSubLocality: String?,
    rawSubAdmin: String?,
    cleanedAdmin: String?,
): String? {
    val locality = rawLocality?.let(::stripChinaLatinSuffix)
    val subLocality = rawSubLocality?.let(::stripChinaLatinSuffix)
    val subAdmin = rawSubAdmin?.let(::stripChinaLatinSuffix)

    if (rawSubLocality != null && isChinaCountyLevelCity(rawSubLocality)) {
        return subLocality
    }
    if (locality != null && (cleanedAdmin == null || !locality.equals(cleanedAdmin, ignoreCase = true))) {
        return locality
    }
    if (subLocality != null) return subLocality
    if (subAdmin != null && (cleanedAdmin == null || !subAdmin.equals(cleanedAdmin, ignoreCase = true))) {
        return subAdmin
    }
    return locality
}

private fun isChinaCountyLevelCity(value: String): Boolean {
    val trimmed = value.trim()
    val lower = trimmed.lowercase(Locale.ROOT)
    return trimmed.endsWith("市") ||
        trimmed.endsWith("县") ||
        lower.endsWith(" shi") ||
        lower.endsWith(" xian") ||
        lower.endsWith(" city") ||
        lower.endsWith(" county")
}

private fun stripChinaLatinSuffix(value: String): String {
    val trimmed = value.trim()
    for (suffix in CHINA_LATIN_SUFFIXES) {
        if (trimmed.length > suffix.length && trimmed.endsWith(suffix, ignoreCase = true)) {
            return trimmed.dropLast(suffix.length).trimEnd()
        }
    }
    return trimmed
}

private fun String?.cleanPart(): String? = this?.trim()?.ifEmpty { null }

private val CHINA_LATIN_SUFFIXES = listOf(" Sheng", " Shi", " Province", " City")

private val US_STATE_ABBREVIATIONS = mapOf(
    "alabama" to "AL",
    "alaska" to "AK",
    "arizona" to "AZ",
    "arkansas" to "AR",
    "california" to "CA",
    "colorado" to "CO",
    "connecticut" to "CT",
    "delaware" to "DE",
    "district of columbia" to "DC",
    "florida" to "FL",
    "georgia" to "GA",
    "hawaii" to "HI",
    "idaho" to "ID",
    "illinois" to "IL",
    "indiana" to "IN",
    "iowa" to "IA",
    "kansas" to "KS",
    "kentucky" to "KY",
    "louisiana" to "LA",
    "maine" to "ME",
    "maryland" to "MD",
    "massachusetts" to "MA",
    "michigan" to "MI",
    "minnesota" to "MN",
    "mississippi" to "MS",
    "missouri" to "MO",
    "montana" to "MT",
    "nebraska" to "NE",
    "nevada" to "NV",
    "new hampshire" to "NH",
    "new jersey" to "NJ",
    "new mexico" to "NM",
    "new york" to "NY",
    "north carolina" to "NC",
    "north dakota" to "ND",
    "ohio" to "OH",
    "oklahoma" to "OK",
    "oregon" to "OR",
    "pennsylvania" to "PA",
    "rhode island" to "RI",
    "south carolina" to "SC",
    "south dakota" to "SD",
    "tennessee" to "TN",
    "texas" to "TX",
    "utah" to "UT",
    "vermont" to "VT",
    "virginia" to "VA",
    "washington" to "WA",
    "west virginia" to "WV",
    "wisconsin" to "WI",
    "wyoming" to "WY",
    "puerto rico" to "PR",
    "guam" to "GU",
    "u.s. virgin islands" to "VI",
    "american samoa" to "AS",
    "northern mariana islands" to "MP",
)
