package app.baybook.domain.model

/** A version number: 3.3.1 of "v3.3.1" or "3.3.1 (abc1234)"; the last part may be left out. */
data class Release(val major: Int, val minor: Int, val patch: Int = 0) : Comparable<Release> {
    /**
     * The part readers are told about on the shelf. The third number is for small fixes,
     * which nobody is asked to update for — so which number goes up at release time is how
     * we decide whether to bother anyone.
     */
    val announced: Release get() = copy(patch = 0)

    override fun compareTo(other: Release) =
        compareValuesBy(this, other, Release::major, Release::minor, Release::patch)

    override fun toString() = if (patch == 0) "$major.$minor" else "$major.$minor.$patch"

    companion object {
        private val NUMBER = Regex("""^v?(\d{1,4})\.(\d{1,4})(?:\.(\d{1,4}))?(?!\d)""")

        fun of(version: String): Release? = NUMBER.find(version)?.let {
            val (major, minor, patch) = it.destructured
            Release(major.toInt(), minor.toInt(), patch.toIntOrNull() ?: 0)
        }
    }
}
