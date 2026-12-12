package io.github.cklithium.tally.domain

import java.text.Normalizer

/** Anything that can be searched: a food or a recipe. */
data class Searchable(val id: String, val kind: Kind, val name: String, val aliases: List<String>)

object Search {
    private val diacritics = Regex("\\p{Mn}+")
    private val nonWord = Regex("[^a-z0-9%]+")
    private val parenthetical = Regex("\\(.*?\\)")

    /** Lower case, accents stripped, punctuation turned into single spaces. */
    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(diacritics, "")
            .lowercase()
            .replace(nonWord, " ")
            .trim()

    /**
     * Score one item against a normalised query; 0 means no match.
     * Exact name/alias > starts-with > word starts-with > contains > all words > fuzzy.
     */
    fun score(item: Searchable, q: String): Int {
        if (q.isEmpty()) return 0
        val name = normalize(item.name)
        val base = normalize(item.name.replace(parenthetical, " "))
        val aliases = item.aliases.map(::normalize)
        val all = listOf(name) + aliases
        return when {
            base == q || name == q -> 1000
            aliases.any { it == q } -> 950
            name.startsWith(q) -> 800
            aliases.any { it.startsWith(q) } -> 700
            all.any { t -> t.split(' ').any { it.startsWith(q) } } -> 600
            all.any { it.contains(q) } -> 500
            q.split(' ').all { w -> all.any { it.contains(w) } } -> 400
            fuzzy(q, all) -> 200
            else -> 0
        }
    }

    /** Each query word is within a small edit distance of the start of some word. */
    private fun fuzzy(q: String, texts: List<String>): Boolean {
        val words = texts.flatMap { it.split(' ') }.filter { it.isNotEmpty() }
        return q.split(' ').filter { it.length >= 3 }.ifEmpty { return false }.all { qw ->
            val allowed = if (qw.length <= 4) 1 else 2
            words.any { w -> levenshtein(qw, w.take(qw.length)) <= allowed || levenshtein(qw, w) <= allowed }
        }
    }

    fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /**
     * Rank [items] for [query]. Recently used ids get a small boost that never lifts an item
     * above a better match tier; shorter names win ties.
     */
    fun rank(items: List<Searchable>, query: String, recentIds: Set<String> = emptySet(), limit: Int = 50): List<Searchable> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        return items.asSequence()
            .map { it to score(it, q) }
            .filter { it.second > 0 }
            .map { (item, s) -> item to s + if (item.id in recentIds) 40 else 0 }
            .sortedWith(compareByDescending<Pair<Searchable, Int>> { it.second }.thenBy { it.first.name.length }.thenBy { it.first.name })
            .take(limit)
            .map { it.first }
            .toList()
    }
}
