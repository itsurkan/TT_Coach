package com.ttcoachai.util

import com.ttcoachai.models.CustomDrillEntity
import com.ttcoachai.repository.CustomDrillRepository
import com.ttcoachai.shared.drill.DrillMetrics
import com.ttcoachai.shared.drill.MovementProfile
import com.ttcoachai.shared.drill.ShippedBaselines

/**
 * Seeds the editable General CustomDrillEntity row on first run (and after any destructive-migration DB
 * wipe) so the app ships with a trainable forehand drill instead of the old hardcoded unlocked Exercise entries (docs/superpowers/specs/2026-07-27-no-calibration-shipped-baseline-design.md
 * §2). Pure decision + entity-construction logic; the Android-specific bits (flag storage,
 * localized name resolution) live at the call site (TTCoachApplication.onCreate()).
 */
object SeededDrillsPolicy {

    const val SEED_ANDRII_ID = "custom_seed_forehand_andrii"
    const val SEED_GENERAL_ID = "custom_seed_forehand_general"
    const val SEED_DRIVE_LOW_ARM_ID = "custom_seed_forehand_drive_low"
    const val SEED_DRIVE_HIGH_ARM_ID = "custom_seed_forehand_drive_high"
    const val SEED_TOPSPIN_BIG_SWING_ID = "custom_seed_forehand_topspin_big_swing"
    const val SEED_TOPSPIN_SHORT_SWING_ID = "custom_seed_forehand_topspin_short_swing"

    /** The retired lesson drill; the id survives only so [retireRemovedSeeds] can delete the row. */
    const val SEED_ROSARIO_ID = "custom_seed_forehand_rosario"
    /** The single pooled drive drill of earlier test builds, replaced by the two drive drills. */
    private const val SEED_POOLED_DRIVE_ID = "custom_seed_forehand_drive"

    /** Earlier default names of General: the drive names, then the topspin names without the stance. */
    private val OLD_GENERAL_NAMES =
        setOf("Forehand Drive General", "Накат справа General", "Forehand Topspin", "Топспін справа")

    data class SeedNames(val generalName: String)

    /**
     * Seeding runs when EITHER the "has ever seeded" flag is unset (first-ever launch) OR
     * [existingDrillCount] is 0 (a destructive-migration DB wipe clears Room's custom_drills
     * table but not SharedPreferences, so the flag alone would never re-seed after a wipe).
     * KNOWN LIMITATION (docs/DESIGN_LIMITATIONS.md L-39): this can't distinguish "wiped by
     * migration" from "player deliberately deleted every custom drill" — the latter also
     * re-triggers seeding on next launch.
     */
    fun shouldSeed(flagAlreadySet: Boolean, existingDrillCount: Int): Boolean =
        !flagAlreadySet || existingDrillCount == 0

    /**
     * The General seed row (the Andrii seed was retired 2026-11-22 — [SEED_ANDRII_ID] survives only
     * so the v2 migration can delete it): `referenceType = "standard"` (no calibration gate — the whole point of
     * this spec). [perPhaseTargetsJson] must be the encoded `ShippedBaselines.protocolDefaultBands()`, which are
     * valid only together with [MovementProfile.WHOLE_STROKE]. `baseTemplate` is self-referential
     * (own drillType), matching how every other NEW-mode custom drill is created
     * (ExerciseEditorActivity.onPrimaryClicked, EditorMode.NEW branch).
     */
    fun buildSeedEntities(
        names: SeedNames,
        nowMs: Long,
        perPhaseTargetsJson: String
    ): List<CustomDrillEntity> = listOf(
        CustomDrillEntity(
            drillType = SEED_GENERAL_ID,
            name = names.generalName,
            baseTemplate = SEED_GENERAL_ID,
            createdAtMs = nowMs,
            referenceType = "standard",
            perPhaseTargetsJson = perPhaseTargetsJson,
            movementProfile = MovementProfile.WHOLE_STROKE,
        ),
    )

    /**
     * Rows added after General (drives: flag `seeded_drills_v8`; big-swing topspin: `seeded_drills_v10`;
     * short-swing topspin: `seeded_drills_v12`) are added once per install, so a deleted row stays deleted,
     * except into an empty table: the same rule as General ([shouldSeed], L-39).
     */
    fun shouldSeedOnce(flagSet: Boolean, tableWasEmpty: Boolean): Boolean = !flagSet || tableWasEmpty

    /**
     * Inserts the lower-arm and higher-arm drive rows unless they exist. The two JSONs must be the encoded
     * `ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS` and `FOREHAND_DRIVE_HIGH_ARM_BANDS`, valid only with
     * [MovementProfile.WHOLE_STROKE]. The list is newest first, so the rows are stamped just before General:
     * it stays on top, then the lower arm, then the higher arm.
     */
    suspend fun seedDrives(
        repo: CustomDrillRepository,
        lowArmName: String,
        highArmName: String,
        nowMs: Long,
        lowArmJson: String,
        highArmJson: String
    ) {
        val lowArmAtMs = repo.get(SEED_GENERAL_ID)?.let { it.createdAtMs - 1 } ?: nowMs
        seedMissing(
            repo,
            listOf(
                builtInRow(SEED_DRIVE_LOW_ARM_ID, lowArmName, lowArmAtMs, lowArmJson),
                builtInRow(SEED_DRIVE_HIGH_ARM_ID, highArmName, lowArmAtMs - 1, highArmJson),
            )
        )
    }

    /**
     * Inserts the big-swing topspin row unless it exists. [json] must be the encoded
     * `ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS`, valid only with [MovementProfile.WHOLE_STROKE].
     * Stamped to sort below the higher-arm drive.
     */
    suspend fun seedTopspinBigSwing(repo: CustomDrillRepository, name: String, nowMs: Long, json: String) =
        seedBelowGeneral(repo, SEED_TOPSPIN_BIG_SWING_ID, name, msBelowGeneral = 3, nowMs, json)

    /**
     * Inserts the short-swing topspin row unless it exists. [json] must be the encoded
     * `ShippedBaselines.FOREHAND_TOPSPIN_SHORT_SWING_BANDS`, valid only with [MovementProfile.WHOLE_STROKE].
     * Stamped to sort right below the big swing.
     */
    suspend fun seedTopspinShortSwing(repo: CustomDrillRepository, name: String, nowMs: Long, json: String) =
        seedBelowGeneral(repo, SEED_TOPSPIN_SHORT_SWING_ID, name, msBelowGeneral = 4, nowMs, json)

    /** Without a General row the stamps count from [nowMs], big swing first. */
    private suspend fun seedBelowGeneral(
        repo: CustomDrillRepository,
        id: String,
        name: String,
        msBelowGeneral: Long,
        nowMs: Long,
        json: String
    ) {
        val atMs = repo.get(SEED_GENERAL_ID)?.let { it.createdAtMs - msBelowGeneral } ?: (nowMs + 3 - msBelowGeneral)
        seedMissing(repo, listOf(builtInRow(id, name, atMs, json)))
    }

    private fun builtInRow(id: String, name: String, createdAtMs: Long, json: String) = CustomDrillEntity(
        drillType = id,
        name = name,
        baseTemplate = id,
        createdAtMs = createdAtMs,
        referenceType = "standard",
        perPhaseTargetsJson = json,
        movementProfile = MovementProfile.WHOLE_STROKE,
    )

    /**
     * Idempotent insert: writes only the [entities] whose `drillType` has no existing row —
     * `CustomDrillDao.upsert` is `OnConflictStrategy.REPLACE`, so calling it unconditionally
     * would silently clobber a player's edits (rename, re-banded targets) on every app start.
     */
    suspend fun seedMissing(repo: CustomDrillRepository, entities: List<CustomDrillEntity>) {
        for (entity in entities) {
            if (repo.get(entity.drillType) == null) {
                repo.save(entity)
            }
        }
    }

    /** One-time band reseed (flag `seeded_drills_v2`): runs when the v2 flag is unset. */
    fun shouldReseed(v2FlagSet: Boolean): Boolean = !v2FlagSet

    /** One-time band reseed (flag `seeded_drills_v3`): v2 shipped bands -> v3, same per-metric merge. */
    fun shouldReseedV3(v3FlagSet: Boolean): Boolean = !v3FlagSet

    /** One-time band reseed (flag `seeded_drills_v4`): v3 knee 130-160 -> 120-155 only. */
    fun shouldReseedV4(v4FlagSet: Boolean): Boolean = !v4FlagSet

    /** One-time key-frame reseed (flag `seeded_drills_v5`): v5 peak-sampled bands -> key-frame bands + the 2 new lower-only keys. */
    fun shouldReseedV5(v5FlagSet: Boolean): Boolean = !v5FlagSet

    private const val BAND_TOLERANCE = 1e-3f

    // The equality check covers open-max bands: Infinity - Infinity is NaN, which is within no tolerance.
    private fun sameValue(a: Float, b: Float): Boolean = a == b || kotlin.math.abs(a - b) <= BAND_TOLERANCE

    private fun sameBand(a: Pair<Float, Float>, b: Pair<Float, Float>): Boolean =
        sameValue(a.first, b.first) && sameValue(a.second, b.second)

    private val WHOLE_STROKE_KEYS = listOf(DrillMetrics.METRIC_KNEE_BEND, DrillMetrics.METRIC_TORSO_LEAN)

    /**
     * Pure per-metric merge. For each seeded row in [existing]: a stored band equal (within
     * [BAND_TOLERANCE], parsed numbers not strings) to [oldDefaults] for that key is replaced by
     * [newDefaults]' band, or removed when the key is absent from [newDefaults] (silent metric);
     * user-edited bands and keys absent from the stored row (possibly blanked) are left alone.
     * Returns only rows that actually changed.
     */
    fun reseedBands(
        existing: List<CustomDrillEntity>,
        oldDefaults: Map<String, Pair<Float, Float>>,
        newDefaults: Map<String, Pair<Float, Float>>,
        include: (CustomDrillEntity) -> Boolean = { it.drillType == SEED_GENERAL_ID }
    ): List<CustomDrillEntity> = existing
        .filter(include)
        .mapNotNull { row ->
            val stored = PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson)
            val merged = LinkedHashMap<String, Pair<Float, Float>>()
            var changed = false
            for ((key, band) in stored) {
                val old = oldDefaults[key]
                if (old != null && sameBand(old, band)) {
                    changed = true
                    newDefaults[key]?.let { merged[key] = it }
                } else {
                    merged[key] = band
                }
            }
            if (changed) row.copy(perPhaseTargetsJson = PerPhaseTargetsCodec.encode(merged)) else null
        }

    /**
     * Adds each of [newKeys] to the seeded row ONLY if the key is absent from its stored JSON. Used for keys
     * that never existed before (v5 `elbow_windup`/`elbow_work`), so "absent" cannot mean "deliberately blanked".
     * Existing (possibly user-set) values are never overwritten. Returns only rows that changed.
     */
    fun addMissingBands(
        existing: List<CustomDrillEntity>,
        newKeys: Map<String, Pair<Float, Float>>,
        include: (CustomDrillEntity) -> Boolean = { it.drillType == SEED_GENERAL_ID }
    ): List<CustomDrillEntity> = existing
        .filter(include)
        .mapNotNull { row ->
            val stored = PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson)
            val missing = newKeys.filterKeys { it !in stored }
            if (missing.isEmpty()) null
            else row.copy(perPhaseTargetsJson = PerPhaseTargetsCodec.encode(LinkedHashMap(stored).apply { putAll(missing) }))
        }

    /** Removes [keys] from the seeded row unconditionally (dead keys, e.g. v5 `elbow_angle`). Returns only changed rows. */
    fun dropKeys(
        existing: List<CustomDrillEntity>,
        keys: Set<String>,
        include: (CustomDrillEntity) -> Boolean = { it.drillType == SEED_GENERAL_ID }
    ): List<CustomDrillEntity> = existing
        .filter(include)
        .mapNotNull { row ->
            val stored = PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson)
            if (stored.keys.none { it in keys }) null
            else row.copy(perPhaseTargetsJson = PerPhaseTargetsCodec.encode(stored.filterKeys { it !in keys }))
        }

    /** Every user-visible drill row: seeds, editor-made, clones and community copies all use `custom_*` ids. */
    fun isUserDrillRow(row: CustomDrillEntity): Boolean = row.drillType.startsWith("custom_")

    /**
     * v5 key-frame migration over EVERY `custom_*` row (not just the seed): per row, bands still equal to an
     * old shipped default (V5, then V3, then V2 sets) move to [current]; `elbow_angle` is dropped
     * unconditionally; [current]'s `elbow_windup`/`elbow_work` are added only if absent. User-edited values stay.
     * Returns ONLY rows whose JSON actually changed (idempotent: a second run returns empty).
     */
    fun migrateKeyFrameV5(
        existing: List<CustomDrillEntity>,
        current: Map<String, Pair<Float, Float>>,
        oldSets: List<Map<String, Pair<Float, Float>>>,
        deadKeys: Set<String>,
        addedKeys: Set<String>
    ): List<CustomDrillEntity> {
        val scope = ::isUserDrillRow
        return existing.filter(scope).mapNotNull { original ->
            var row = original
            for (old in oldSets) row = reseedBands(listOf(row), old, current, scope).singleOrNull() ?: row
            row = dropKeys(listOf(row), deadKeys, scope).singleOrNull() ?: row
            row = addMissingBands(listOf(row), current.filterKeys { it in addedKeys }, scope).singleOrNull() ?: row
            if (row.perPhaseTargetsJson != original.perPhaseTargetsJson) row else null
        }
    }

    /** Applies [migrateKeyFrameV5] to all rows; writes only the changed ones. */
    suspend fun migrateKeyFrameV5(
        repo: CustomDrillRepository,
        current: Map<String, Pair<Float, Float>>,
        oldSets: List<Map<String, Pair<Float, Float>>>,
        deadKeys: Set<String>,
        addedKeys: Set<String>
    ) {
        for (updated in migrateKeyFrameV5(repo.getAll(), current, oldSets, deadKeys, addedKeys)) repo.save(updated)
    }

    suspend fun dropKeys(repo: CustomDrillRepository, keys: Set<String>) {
        val rows = listOfNotNull(repo.get(SEED_GENERAL_ID))
        for (updated in dropKeys(rows, keys)) repo.save(updated)
    }

    suspend fun addMissingBands(repo: CustomDrillRepository, newKeys: Map<String, Pair<Float, Float>>) {
        val rows = listOfNotNull(repo.get(SEED_GENERAL_ID))
        for (updated in addMissingBands(rows, newKeys)) repo.save(updated)
    }

    suspend fun reseedBands(
        repo: CustomDrillRepository,
        oldDefaults: Map<String, Pair<Float, Float>>,
        newDefaults: Map<String, Pair<Float, Float>>
    ) {
        val rows = listOfNotNull(repo.get(SEED_GENERAL_ID))
        for (updated in reseedBands(rows, oldDefaults, newDefaults)) repo.save(updated)
    }

    /**
     * Moves the seeded General row to whole-stroke leg and lean measurement. Applies only while the row's
     * profile is still [MovementProfile.GENERAL], which makes it run once without a flag. User clones are not
     * touched. Stored `knee_bend`/`torso_lean` move to [newBands] even if edited (the old numbers described
     * another leg and moment); blanked ones stay blank. `stroke_speed` is removed only if still the [v6Bands]
     * default. A row without a `shoulder_turn` band gets the one in [newBands] (no released build stored that
     * key, so absent cannot mean blanked). Returns only rows that changed.
     */
    fun upgradeGeneralToWholeStroke(
        existing: List<CustomDrillEntity>,
        newBands: Map<String, Pair<Float, Float>>,
        v6Bands: Map<String, Pair<Float, Float>>
    ): List<CustomDrillEntity> = existing
        .filter { it.drillType == SEED_GENERAL_ID && it.movementProfile == MovementProfile.GENERAL }
        .map { row ->
            val bands = LinkedHashMap(PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson))
            for (key in WHOLE_STROKE_KEYS) {
                val new = newBands[key]
                if (key in bands && new != null) bands[key] = new
            }
            val speed = bands[DrillMetrics.METRIC_STROKE_SPEED]
            val oldSpeed = v6Bands[DrillMetrics.METRIC_STROKE_SPEED]
            if (speed != null && oldSpeed != null && sameBand(speed, oldSpeed)) {
                bands.remove(DrillMetrics.METRIC_STROKE_SPEED)
            }
            newBands[DrillMetrics.METRIC_SHOULDER_TURN]?.let {
                bands.getOrPut(DrillMetrics.METRIC_SHOULDER_TURN) { it }
            }
            row.copy(
                perPhaseTargetsJson = PerPhaseTargetsCodec.encode(bands),
                movementProfile = MovementProfile.WHOLE_STROKE
            )
        }

    suspend fun upgradeGeneralToWholeStroke(
        repo: CustomDrillRepository,
        newBands: Map<String, Pair<Float, Float>>,
        v6Bands: Map<String, Pair<Float, Float>>
    ) {
        val rows = listOfNotNull(repo.get(SEED_GENERAL_ID))
        for (updated in upgradeGeneralToWholeStroke(rows, newBands, v6Bands)) repo.save(updated)
    }

    /**
     * `seeded_drills_v9`: the topspin norm now comes from lessons. In the General row and its clones, bands still
     * equal to [v7Bands] move to [newBands]; edited bands stay, blanked ones stay blank. Rows with the `general`
     * profile are left alone: [newBands] are valid only with [MovementProfile.WHOLE_STROKE].
     * Returns only rows that changed.
     */
    fun moveTopspinToLessonBands(
        existing: List<CustomDrillEntity>,
        v7Bands: Map<String, Pair<Float, Float>>,
        newBands: Map<String, Pair<Float, Float>>
    ): List<CustomDrillEntity> = reseedBands(existing, v7Bands, newBands) { isWholeStrokeDrillOf(it, SEED_GENERAL_ID) }

    /** The built-in row [id] or a clone of it, measured the way the built-in bands require. */
    private fun isWholeStrokeDrillOf(row: CustomDrillEntity, id: String): Boolean =
        (row.drillType == id || row.baseTemplate == id) && row.movementProfile == MovementProfile.WHOLE_STROKE

    suspend fun moveTopspinToLessonBands(
        repo: CustomDrillRepository,
        v7Bands: Map<String, Pair<Float, Float>>,
        newBands: Map<String, Pair<Float, Float>>
    ) {
        for (updated in moveTopspinToLessonBands(repo.getAll(), v7Bands, newBands)) repo.save(updated)
    }

    /** A built-in drill's current bands and every earlier default of each of them. */
    private class BuiltInBands(
        val now: Map<String, ClosedRange<Double>>,
        val earlier: Map<String, List<ClosedRange<Double>>>
    )

    private val BUILT_IN_BANDS = with(ShippedBaselines) {
        mapOf(
            SEED_GENERAL_ID to BuiltInBands(FOREHAND_TOPSPIN_LOW_STANCE_BANDS, TOPSPIN_LOW_STANCE_EARLIER_DEFAULTS),
            SEED_TOPSPIN_BIG_SWING_ID to
                BuiltInBands(FOREHAND_TOPSPIN_BIG_SWING_BANDS, TOPSPIN_BIG_SWING_EARLIER_DEFAULTS),
            SEED_DRIVE_LOW_ARM_ID to BuiltInBands(FOREHAND_DRIVE_LOW_ARM_BANDS, DRIVE_LOW_ARM_EARLIER_DEFAULTS),
            SEED_DRIVE_HIGH_ARM_ID to BuiltInBands(FOREHAND_DRIVE_HIGH_ARM_BANDS, DRIVE_HIGH_ARM_EARLIER_DEFAULTS),
        )
    }

    private fun ClosedRange<Double>.toPair(): Pair<Float, Float> = start.toFloat() to endInclusive.toFloat()

    /**
     * `seeded_drills_v12`: the built-in bands became narrow. In each built-in drill and its clones, a band still
     * equal to any earlier default of that drill moves to the current one; edited bands stay, blanked ones stay
     * blank. Returns only rows that changed.
     */
    fun moveBuiltInsToNarrowBands(existing: List<CustomDrillEntity>): List<CustomDrillEntity> =
        existing.mapNotNull { row ->
            val bands = BUILT_IN_BANDS.entries.firstOrNull { isWholeStrokeDrillOf(row, it.key) }?.value
                ?: return@mapNotNull null
            var changed = false
            val moved = PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson).mapValues { (key, stored) ->
                val now = bands.now[key]?.toPair()
                val isEarlier = bands.earlier[key].orEmpty().any { sameBand(it.toPair(), stored) }
                if (now != null && isEarlier && !sameBand(now, stored)) {
                    changed = true
                    now
                } else {
                    stored
                }
            }
            if (changed) row.copy(perPhaseTargetsJson = PerPhaseTargetsCodec.encode(moved)) else null
        }

    suspend fun moveBuiltInsToNarrowBands(repo: CustomDrillRepository) {
        for (updated in moveBuiltInsToNarrowBands(repo.getAll())) repo.save(updated)
    }

    /**
     * General's norm is the forehand topspin, so a row still carrying an old default name gets [newName];
     * a name the player chose stays. Returns only the renamed row.
     */
    fun renameGeneralToTopspin(existing: List<CustomDrillEntity>, newName: String): List<CustomDrillEntity> =
        existing
            .filter { it.drillType == SEED_GENERAL_ID && it.name in OLD_GENERAL_NAMES && it.name != newName }
            .map { it.copy(name = newName) }

    suspend fun renameGeneralToTopspin(repo: CustomDrillRepository, newName: String) {
        val rows = listOfNotNull(repo.get(SEED_GENERAL_ID))
        for (updated in renameGeneralToTopspin(rows, newName)) repo.save(updated)
    }

    /** Deletes ONLY the retired lesson and pooled drive rows (even if user-edited). No-op if absent. */
    suspend fun retireRemovedSeeds(repo: CustomDrillRepository) {
        for (id in listOf(SEED_ROSARIO_ID, SEED_POOLED_DRIVE_ID)) {
            if (repo.get(id) != null) repo.delete(id)
        }
    }

    /** v2 migration: deletes ONLY the retired Andrii seed row (even if user-edited). No-op if absent. */
    suspend fun retireAndriiSeed(repo: CustomDrillRepository) {
        if (repo.get(SEED_ANDRII_ID) != null) repo.delete(SEED_ANDRII_ID)
    }
}
