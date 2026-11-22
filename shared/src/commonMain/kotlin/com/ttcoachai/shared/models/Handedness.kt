package com.ttcoachai.shared.models

/** Playing hand. [baselineString] matches PersonalBaseline.drillerHandedness values. */
enum class Handedness(val baselineString: String) {
    RIGHT("right"),
    LEFT("left");

    companion object {
        /** Maps the persisted "playing hand is right" setting (default true) to [Handedness]. */
        fun fromPlayingHandRight(right: Boolean): Handedness = if (right) RIGHT else LEFT

        /** Parses a stored `drillerHandedness`. Missing/unknown = RIGHT: every legacy baseline was right-handed. */
        fun fromBaselineString(value: String?): Handedness =
            if (value?.trim()?.lowercase() == LEFT.baselineString) LEFT else RIGHT

        /** True when a baseline stored with [stored] handedness may be used by a player who is [current]. */
        fun baselineMatches(stored: String?, current: Handedness): Boolean =
            fromBaselineString(stored) == current
    }
}
