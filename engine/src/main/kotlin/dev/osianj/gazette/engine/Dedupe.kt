package dev.osianj.gazette.engine

import java.text.Normalizer

/** A story and every copy of it found across feeds. [lead] is the copy that gets printed. */
data class StoryCluster(val lead: EngineArticle, val members: List<EngineArticle>) {
    val feedIds: Set<Long> get() = members.mapTo(LinkedHashSet()) { it.feedId }
    val otherFeeds: List<Long> get() = feedIds.filter { it != lead.feedId }
}

/**
 * Groups articles that are the same story: identical canonical URL, or headlines whose
 * significant words overlap enough (Jaccard ≥ threshold with a minimum number of shared words)
 * and that were published within a day and a half of each other.
 *
 * Deliberately conservative: showing a duplicate is better than hiding a different story.
 */
class Deduper(private val config: LayoutConfig) {

    /**
     * @param priority lower is better; the best-priority copy leads its cluster, newest first on ties.
     * @return clusters ordered by their lead's priority, then recency.
     */
    fun cluster(articles: List<EngineArticle>, priority: (EngineArticle) -> Int): List<StoryCluster> {
        val n = articles.size
        val parent = IntArray(n) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        // Same canonical URL.
        articles.indices.groupBy { articles[it].canonicalUrl }.values.forEach { group ->
            group.drop(1).forEach { union(group[0], it) }
        }

        // Similar headlines: only compare pairs that share at least one token.
        val tokens = articles.map { TitleTokens.of(it.title) }
        val byToken = HashMap<String, MutableList<Int>>()
        tokens.forEachIndexed { i, set -> set.forEach { byToken.getOrPut(it) { mutableListOf() }.add(i) } }
        val compared = HashSet<Long>()
        for (postings in byToken.values) {
            if (postings.size < 2) continue
            for (x in postings.indices) for (y in x + 1 until postings.size) {
                val a = postings[x]
                val b = postings[y]
                if (!compared.add(a.toLong() * n + b)) continue
                if (find(a) == find(b)) continue
                if (sameStory(articles[a], tokens[a], articles[b], tokens[b])) union(a, b)
            }
        }

        val comparator = compareBy<EngineArticle>(priority).thenByDescending { it.publishedAt }.thenBy { it.id }
        return articles.indices.groupBy(::find).values
            .map { idx ->
                val members = idx.map { articles[it] }.sortedWith(comparator)
                StoryCluster(lead = members.first(), members = members)
            }
            .sortedWith(compareBy<StoryCluster>({ priority(it.lead) }).thenByDescending { it.lead.publishedAt }.thenBy { it.lead.id })
    }

    private fun sameStory(a: EngineArticle, ta: Set<String>, b: EngineArticle, tb: Set<String>): Boolean {
        if (kotlin.math.abs(a.publishedAt - b.publishedAt) > config.dedupeMaxApartMillis) return false
        val shared = ta.count { it in tb }
        if (shared < config.dedupeMinSharedTokens) return false
        val union = ta.size + tb.size - shared
        return union > 0 && shared.toDouble() / union >= config.dedupeThreshold
    }
}

/** Significant, lightly stemmed words of a headline. */
object TitleTokens {
    private val stopwords = setOf(
        "a", "an", "the", "and", "or", "but", "of", "to", "in", "on", "at", "for", "by", "with",
        "from", "as", "is", "are", "was", "were", "be", "been", "it", "its", "this", "that",
        "these", "those", "after", "over", "into", "about", "up", "out", "new", "says", "say",
        "said", "will", "has", "have", "had", "how", "why", "what", "who", "when", "you", "your",
        "we", "our", "they", "their", "he", "she", "his", "her", "not", "no", "than", "more",
        "amid", "vs", "via", "just", "now", "can", "could", "would", "should", "may", "might",
    )

    fun of(title: String): Set<String> {
        val folded = Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("['’]s\\b"), "")
            .replace(Regex("[^\\p{L}\\p{N}%$£€]+"), " ")
        return folded.split(' ')
            .asSequence()
            .filter { it.isNotEmpty() && it !in stopwords }
            .filter { it.length > 1 || it[0].isDigit() }
            .map(::stem)
            .toSet()
    }

    private fun stem(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us") -> word.dropLast(1)
        else -> word
    }
}
