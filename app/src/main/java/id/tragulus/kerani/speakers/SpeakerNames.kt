package id.tragulus.kerani.speakers

/** Mencocokkan nama pembicara yang sudah diberikan pengguna dengan hasil pengenalan baru pada rekaman yang sama. */
object SpeakerNames {
    private val DEFAULT = Regex("(Pembicara|Speaker) \\d+")

    /** Audio dan modelnya sama, jadi sidik suara orang yang sama hampir identik. */
    private const val SAME = 0.9f

    /** Nama orang yang diberikan pengguna atau dikenali dari profil suara; "Pembicara N" bukan nama. */
    fun known(names: List<String>): List<String> =
        names.map { it.trim() }.filter { it.isNotEmpty() && !DEFAULT.matches(it) }.distinct()

    /** Nama untuk tiap [centroids], atau null bila belum pernah dinamai. Satu nama hanya dipakai sekali. */
    fun keep(given: List<Pair<String, FloatArray>>, centroids: List<FloatArray>): List<String?> {
        val left = given.filterNot { DEFAULT.matches(it.first) }.toMutableList()
        return centroids.map { c ->
            left.filter { it.second.size == c.size }
                .maxByOrNull { Embeddings.cosine(it.second, c) }
                ?.takeIf { Embeddings.cosine(it.second, c) >= SAME }
                ?.also { left.remove(it) }?.first
        }
    }
}
