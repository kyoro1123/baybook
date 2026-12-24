package app.baybook.domain.model

/**
 * The part of a version number readers are told about: 3.3 of "v3.3.1" or "3.3.1 (abc1234)".
 * The third number is for small fixes, which nobody is asked to update for — so which
 * number goes up at release time is how we decide whether to bother anyone.
 */
data class Release(val major: Int, val minor: Int) : Comparable<Release> {
    override fun compareTo(other: Release) = compareValuesBy(this, other, Release::major, Release::minor)
    override fun toString() = "$major.$minor"

    companion object {
        private val NUMBER = Regex("""^v?(\d{1,4})\.(\d{1,4})(\D|$)""")

        fun of(version: String): Release? = NUMBER.find(version)?.let {
            Release(it.groupValues[1].toInt(), it.groupValues[2].toInt())
        }
    }
}
