package com.yoreader.app.tts

/**
 * Well-known Italian names respelled for a voice that would read them by its own
 * language's rules: the Spanish voice says "Giorgia" as "Jiorjia" and German as
 * "Gi-orgia", where Italian has "Jor-ja". In Spanish it becomes "Yorya", in German
 * "Dschordscha". English, French and other voices are left alone.
 *
 * Only names in [NAMES]: Italian spelling can't be told apart from the same letters in
 * another language ("Sergio", "Lucía" and "Ángela" are Spanish names too).
 */
object ItalianNames {

    /** Grave accent: Italian stress when it isn't on the second-to-last syllable. */
    private val NAMES = listOf(
        "Giorgia", "Giorgio", "Giovanni", "Giovanna", "Giuseppe", "Giuseppina", "Giulia", "Giulio",
        "Giuliano", "Giuliana", "Gianni", "Gianna", "Gianluca", "Giancarlo", "Gianfranco", "Gianluigi",
        "Giàcomo", "Giada", "Gioia", "Giotto", "Gino", "Gigi", "Luigi", "Àngelo", "Biagio",
        "Francesca", "Cèsare", "Marcello", "Puccini", "Botticelli", "Gucci", "Michelangelo",
        "Machiavelli", "Draghi", "Pinocchio",
    )

    private val stressed: Map<String, String> = NAMES.associateBy { plain(it) }

    private val NAME = Regex("(?<!\\p{L})(${stressed.keys.joinToString("|")})(?!\\p{L})")

    private const val V = "[aeiouàèìòù]"
    private const val FRONT = "[eiè]"

    /** Italian letters → the Spanish or German ones for the same sound, longest first. */
    private val SPANISH = listOf(
        "cch(?=$FRONT)" to "qu", "cci(?=$V)" to "ch", "ggi(?=$V)" to "y", "cc(?=$FRONT)" to "ch",
        "gg(?=$FRONT)" to "y", "gli(?=$V)" to "ll", "gn" to "ñ", "ch(?=$FRONT)" to "qu",
        "gh(?=$FRONT)" to "gu", "ci(?=$V)" to "ch", "gi(?=$V)" to "y", "c(?=$FRONT)" to "ch",
        "g(?=$FRONT)" to "y", "ll" to "l",
    )
    private val GERMAN = listOf(
        "cch(?=$FRONT)" to "ck", "cci(?=$V)" to "tsch", "ggi(?=$V)" to "dsch", "cc(?=$FRONT)" to "tsch",
        "gg(?=$FRONT)" to "dsch", "gli(?=$V)" to "lj", "gn" to "nj", "ch(?=$FRONT)" to "k",
        "gh(?=$FRONT)" to "g", "ci(?=$V)" to "tsch", "gi(?=$V)" to "dsch", "sc(?=$FRONT)" to "sch",
        "c(?=$FRONT)" to "tsch", "g(?=$FRONT)" to "dsch", "c(?=[aou])" to "k", "v" to "w",
    )

    private val RULES: Map<String, Pair<Regex, List<String>>> = mapOf(
        "es" to compile(SPANISH),
        "de" to compile(GERMAN),
    )

    /** One pattern with a group per rule, and each rule's letters, in the same order. */
    private fun compile(rules: List<Pair<String, String>>): Pair<Regex, List<String>> =
        Regex(rules.joinToString("|") { "(${it.first})" }) to rules.map { it.second }

    /** Italian names in [text] respelled for a voice in [language], as ranges of [text] and their new spelling. */
    fun respellings(text: String, language: String): List<Pair<IntRange, String>> {
        val lang = language.substringBefore('-')
        if (lang !in RULES) return emptyList()
        return NAME.findAll(text).map { it.range to respell(stressed.getValue(it.value), lang) }.toList()
    }

    /** [name] (with its grave accent, if any) spelled for [language] ("es" or "de"). */
    internal fun respell(name: String, language: String): String {
        val (pattern, sounds) = RULES.getValue(language)
        var out = pattern.replace(name.lowercase()) { m ->
            sounds[(1..sounds.size).first { m.groups[it] != null } - 1]
        }
        out = if (language == "es") out.map { acute(it) }.joinToString("") else plain(out)
        return out.replaceFirstChar { it.uppercaseChar() }
    }

    private fun acute(c: Char): Char = "àèìòù".indexOf(c).let { if (it < 0) c else "áéíóú"[it] }

    private fun plain(s: String): String = s.map { c ->
        "àèìòùÀÈÌÒÙ".indexOf(c).let { if (it < 0) c else "aeiouAEIOU"[it] }
    }.joinToString("")
}
