package app.monivie.geo

import app.monivie.data.Sport

/**
 * Jeu de « S.K.A.T.E. » (ou « B.I.K.E. » en BMX) entre amis : le meneur tente une figure ;
 * s'il la plaque, chacun des autres doit la refaire, et prend une lettre s'il la rate.
 * S'il la rate, la main passe au suivant. Le mot complet élimine ; le dernier en jeu gagne.
 */
data class SkateGame(
    val word: String,
    val players: List<String>,
    val letters: List<Int> = List(players.size) { 0 },
    /** Le meneur (celui qui propose la figure). */
    val setter: Int = 0,
    /** Ceux qui doivent encore refaire la figure plaquée par le meneur (vide : au meneur de tenter). */
    val toCopy: List<Int> = emptyList(),
    val trick: String? = null,
) {
    fun out(i: Int) = letters[i] >= word.length
    val alive get() = players.indices.filter { !out(it) }
    val winner get() = alive.singleOrNull()
    val over get() = winner != null
    /** À qui c'est de jouer. */
    val turn get() = toCopy.firstOrNull() ?: setter
    fun lettersOf(i: Int) = word.take(letters[i]).toList().joinToString(".") + if (letters[i] > 0) "." else ""

    private fun nextAlive(from: Int, l: List<Int> = letters): Int {
        for (k in 1..players.size) { val j = (from + k) % players.size; if (l[j] < word.length) return j }
        return from
    }

    /** Le joueur dont c'est le tour a [landed] (plaqué) ou raté la figure. */
    fun play(landed: Boolean, trickName: String? = null): SkateGame {
        if (over) return this
        if (toCopy.isEmpty()) {
            // Le meneur tente
            return if (landed) copy(toCopy = alive.filter { it != setter }.let { o -> o.sortedBy { (it - setter + players.size) % players.size } }, trick = trickName)
            else copy(setter = nextAlive(setter), trick = null)
        }
        val p = toCopy.first()
        val l = if (landed) letters else letters.toMutableList().also { it[p]++ }
        val rest = toCopy.drop(1).filter { l[it] < word.length }
        val g = copy(letters = l, toCopy = rest, trick = if (rest.isEmpty()) null else trick)
        // Le meneur garde la main tant qu'il plaque ses figures
        return g
    }

    companion object {
        fun wordFor(sport: Sport) = if (sport == Sport.BMX) "BIKE" else "SKATE"
    }
}
