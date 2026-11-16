package com.fanson.ime.engine

import java.util.Locale

/** A deliberately limited spelling list, authored here rather than imported.
 * Only formats existing dictionary candidates; it adds no words or ranking rules.
 * Ambiguous forms such as may, march, august, turkey and polish stay unchanged. */
internal object EnglishProperNames {
    private val forms = listOf(
        "English", "England", "Britain", "British", "China", "Chinese",
        "Japan", "Japanese", "Korea", "Korean", "France", "French",
        "Germany", "German", "Spain", "Spanish", "Italy", "Italian",
        "Canada", "Canadian", "Australia", "Australian", "America", "American",
        "Europe", "European", "Asia", "Asian", "Africa", "African",
        "India", "Indian", "Russia", "Russian", "Brazil", "Brazilian",
        "Portugal", "Portuguese", "London", "Paris", "Beijing", "Shanghai",
        "Tokyo", "Seoul", "Berlin", "Moscow",
        "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
        "January", "February", "April", "June", "July", "September", "October", "November", "December"
    ).associateBy { it.lowercase(Locale.ROOT) }

    fun canonical(word: String): String = forms[word] ?: word
}
