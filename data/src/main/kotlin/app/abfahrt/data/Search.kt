package app.abfahrt.data

/** In-memory station search. Ranks exact, then prefix, then word prefix, then contains; ties by number of lines. */
class SearchIndex(private val stations: List<Station>, private val keys: List<List<String>>) {
    fun search(query: String, limit: Int = 20): List<Station> = trace("db:search") {
        val q = Normalizer.normalize(query)
        if (q.isEmpty()) return emptyList()
        val long = Normalizer.normalize(query, longUmlauts = true)
        val hits = ArrayList<Long>()
        for (i in stations.indices) {
            var best = NONE
            for (key in keys[i]) best = minOf(best, rank(key, q), if (long == q) NONE else rank(key, long))
            if (best != NONE) hits += (best.toLong() shl 40) or ((1000L - stations[i].lineCount) shl 20) or i.toLong()
        }
        hits.sort()
        return hits.take(limit).map { stations[(it and 0xFFFFF).toInt()] }
    }

    private fun rank(key: String, q: String): Int {
        val at = key.indexOf(q)
        return when {
            at < 0 -> NONE
            at == 0 && key.length == q.length -> 0
            at == 0 -> 1
            key.contains(" $q") -> 2
            else -> 3
        }
    }

    private companion object {
        const val NONE = 9
    }
}
