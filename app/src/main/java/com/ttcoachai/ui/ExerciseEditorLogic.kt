package com.ttcoachai.ui

import com.ttcoachai.shared.drill.CueSidePolicy
import com.ttcoachai.shared.drill.DrillMetrics
import com.ttcoachai.shared.drill.MovementProfile
import com.ttcoachai.shared.drill.PostureSampling

/**
 * Pure, Android-free helper logic for the Exercise editor screens (10c New / 10d Clone/Edit).
 * Kept in its own file with no Android / org.json imports so it is unit-testable on the JVM
 * without Robolectric, mirroring [SwipeSettle.kt].
 */

enum class EditorMode { NEW, CLONE, EDIT }

const val REFERENCE_STANDARD: String = "standard"
const val REFERENCE_BASELINE: String = "baseline"

// Delegate to com.ttcoachai.shared.drill.DrillFocus so the editor's focus keys and the live
// training path's metric-gating keys (TrainingActivity -> DrillFocus.filterRules/filterBands)
// can't drift apart.
const val FOCUS_ARM: String = com.ttcoachai.shared.drill.DrillFocus.ARM
const val FOCUS_SHOULDERS: String = com.ttcoachai.shared.drill.DrillFocus.SHOULDERS
const val FOCUS_LEGS: String = com.ttcoachai.shared.drill.DrillFocus.LEGS
const val FOCUS_CORE: String = com.ttcoachai.shared.drill.DrillFocus.CORE
const val FOCUS_HIPS: String = com.ttcoachai.shared.drill.DrillFocus.HIPS

/** Canonical ordering used whenever focus keys are serialized or listed. */
val FOCUS_ORDER: List<String> = com.ttcoachai.shared.drill.DrillFocus.ORDER

/** Focus key -> contributed metric name(s), applied in [FOCUS_ORDER] to derive canonical metric order. */
private val FOCUS_TO_METRICS: Map<String, List<String>> = mapOf(
    FOCUS_ARM to listOf("elbow"),
    FOCUS_SHOULDERS to listOf("shoulder"),
    FOCUS_LEGS to listOf("knees"),
    FOCUS_CORE to listOf("torso tilt", "shoulder tilt"),
    FOCUS_HIPS to listOf("hips"),
)

data class EditorState(
    val name: String,
    val focusKeys: Set<String>,
    val referenceType: String,
    val strictnessX: Float,
    val perPhaseTargetsJson: String,
    val baselineId: Long?,
) {
    companion object {
        fun emptyNew() = EditorState(
            name = "",
            focusKeys = emptySet(),
            referenceType = REFERENCE_STANDARD,
            strictnessX = 1.0f,
            perPhaseTargetsJson = "",
            baselineId = null,
        )
    }
}

/** Split a CSV of focus keys, trimming whitespace and dropping blank entries. */
fun parseFocusCsv(csv: String): Set<String> =
    csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

/** Serialize focus keys in canonical [FOCUS_ORDER], dropping any unrecognized keys. */
fun focusToCsv(keys: Set<String>): String =
    FOCUS_ORDER.filter { it in keys }.joinToString(",")

/**
 * Map focus keys to the metrics they activate, deduplicated and returned in canonical metric
 * order (derived by walking [FOCUS_ORDER] and appending each focus's metrics if not already seen).
 */
fun activeMetricsFor(keys: Set<String>): List<String> {
    val result = mutableListOf<String>()
    for (focus in FOCUS_ORDER) {
        if (focus !in keys) continue
        for (metric in FOCUS_TO_METRICS.getValue(focus)) {
            if (metric !in result) result.add(metric)
        }
    }
    return result
}

/** Build a clone display name by appending [copySuffix] to [sourceName], space-separated. */
fun cloneName(sourceName: String, copySuffix: String): String = "$sourceName $copySuffix"

/** Resolve the editor's initial name field for a given [mode]. */
fun nameForMode(mode: EditorMode, sourceName: String, copySuffix: String): String =
    when (mode) {
        EditorMode.NEW -> ""
        EditorMode.CLONE -> cloneName(sourceName, copySuffix)
        EditorMode.EDIT -> sourceName
    }

/**
 * Resolve the editor's initial [EditorState] for a given [mode].
 *
 * - NEW: a blank [EditorState.emptyNew], [source] is ignored.
 * - CLONE: requires non-null [source]; the clone keeps focus/strictness/per-phase targets but
 *   gets a suffixed name, resets reference type to [REFERENCE_STANDARD], and clears baselineId
 *   (a clone is not yet calibrated).
 * - EDIT: requires non-null [source]; returned unchanged.
 */
fun stateForMode(mode: EditorMode, source: EditorState?, copySuffix: String): EditorState =
    when (mode) {
        EditorMode.NEW -> EditorState.emptyNew()
        EditorMode.CLONE -> {
            val src = requireNotNull(source) { "source must not be null for CLONE mode" }
            src.copy(
                name = cloneName(src.name, copySuffix),
                referenceType = REFERENCE_STANDARD,
                baselineId = null,
            )
        }
        EditorMode.EDIT -> requireNotNull(source) { "source must not be null for EDIT mode" }
    }

/** Texts of an advanced row's "from" and "to" fields for a stored band; an open max shows as a blank "to". */
fun bandFieldTexts(band: Pair<Float, Float>): Pair<String, String> {
    fun text(value: Float) = if (value == kotlin.math.floor(value)) value.toInt().toString() else value.toString()
    return text(band.first) to if (band.second.isInfinite()) "" else text(band.second)
}

/**
 * The band an advanced row saves, or null when the row saves none. A blank "to" is a valid open max for the
 * lower-only metrics; other rows need both numbers.
 */
fun bandFromFieldTexts(metricKey: String, from: String, to: String): Pair<Float, Float>? {
    val low = from.toFloatOrNull() ?: return null
    if (to.isEmpty()) return if (metricKey in CueSidePolicy.LOWER_ONLY) low to Float.POSITIVE_INFINITY else null
    return low to (to.toFloatOrNull() ?: return null)
}

/** The template a saved row carries: a clone keeps its source's, an edit keeps its own. */
fun baseTemplateForSave(mode: EditorMode, drillType: String, extraTemplate: String, loadedTemplate: String?): String =
    when (mode) {
        EditorMode.NEW -> drillType
        EditorMode.CLONE -> extraTemplate.ifEmpty { drillType }
        EditorMode.EDIT -> loadedTemplate ?: drillType
    }

/**
 * `movementProfile` to persist: EDIT and CLONE keep the source row's value (null when the source has no row,
 * e.g. a built-in preset); NEW has none. A drill's bands are only valid with the profile they were made for.
 */
fun movementProfileForSave(mode: EditorMode, loadedProfile: String?): String? =
    if (mode == EditorMode.NEW) null else loadedProfile

/** `sharedCommunityId` to persist: only EDIT is the published drill; a new drill or a copy is private. */
fun sharedCommunityIdForSave(mode: EditorMode, loadedId: String?): String? =
    if (mode == EditorMode.EDIT) loadedId else null

/** Whether the given reference type requires a personal-baseline calibration before use. */
fun isCalibrationRequired(referenceType: String): Boolean = referenceType == REFERENCE_BASELINE

/**
 * True for the rows a drill with [movementProfile] measures over the whole stroke (front knee, torso lean).
 * They get their own label and no personal-baseline hint: the baseline holds wind-up values.
 */
fun isWholeStrokeRow(metricKey: String, movementProfile: String?): Boolean =
    MovementProfile.forKey(movementProfile).postureSampling == PostureSampling.WHOLE_STROKE &&
        (metricKey == DrillMetrics.METRIC_KNEE_BEND || metricKey == DrillMetrics.METRIC_TORSO_LEAN)

