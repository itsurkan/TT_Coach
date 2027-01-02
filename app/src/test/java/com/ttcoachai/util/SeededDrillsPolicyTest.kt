package com.ttcoachai.util

import com.ttcoachai.db.CustomDrillDao
import com.ttcoachai.models.CustomDrillEntity
import com.ttcoachai.repository.CustomDrillRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeededDrillsPolicyTest {

    private class FakeCustomDrillDao : CustomDrillDao {
        val rows = mutableMapOf<String, CustomDrillEntity>()

        override suspend fun upsert(entity: CustomDrillEntity) {
            rows[entity.drillType] = entity
        }

        override suspend fun getAll(): List<CustomDrillEntity> = rows.values.toList()

        override suspend fun getByDrillType(drillType: String): CustomDrillEntity? = rows[drillType]

        override suspend fun count(): Int = rows.size

        override suspend fun deleteByDrillType(drillType: String) {
            rows.remove(drillType)
        }

        override suspend fun getBySharedCommunityId(communityId: String): CustomDrillEntity? =
            rows.values.firstOrNull { it.sharedCommunityId == communityId }
    }

    private val names = SeededDrillsPolicy.SeedNames(generalName = "Forehand Drive General")

    @Test
    fun shouldSeedWhenFlagUnsetAndTableEmpty() {
        assertTrue(SeededDrillsPolicy.shouldSeed(flagAlreadySet = false, existingDrillCount = 0))
    }

    @Test
    fun shouldNotSeedWhenFlagSetAndDrillsPresent() {
        assertFalse(SeededDrillsPolicy.shouldSeed(flagAlreadySet = true, existingDrillCount = 2))
    }

    @Test
    fun shouldReSeedWhenFlagSetButTableWiped() {
        assertTrue(SeededDrillsPolicy.shouldSeed(flagAlreadySet = true, existingDrillCount = 0))
    }

    @Test
    fun freshInstallSeedsOnlyGeneral() {
        val entities = SeededDrillsPolicy.buildSeedEntities(names, nowMs = 1000L, perPhaseTargetsJson = "{}")
        assertEquals(1, entities.size)
        val general = entities.single()
        assertEquals(SeededDrillsPolicy.SEED_GENERAL_ID, general.drillType)
        assertEquals("Forehand Drive General", general.name)
        assertEquals("standard", general.referenceType)
        assertEquals("whole_stroke", general.movementProfile)
        assertEquals("{}", general.perPhaseTargetsJson)
    }

    @Test
    fun seedMissingDoesNotClobberExistingRow() = runBlocking {
        val dao = FakeCustomDrillDao()
        val repo = CustomDrillRepository(dao)
        dao.upsert(CustomDrillEntity(
            drillType = SeededDrillsPolicy.SEED_GENERAL_ID, name = "My renamed drill",
            baseTemplate = SeededDrillsPolicy.SEED_GENERAL_ID, createdAtMs = 1L,
            referenceType = "standard", perPhaseTargetsJson = "custom edits"
        ))
        SeededDrillsPolicy.seedMissing(repo, SeededDrillsPolicy.buildSeedEntities(names, 2000L, "{}"))
        assertEquals("My renamed drill", dao.rows.getValue(SeededDrillsPolicy.SEED_GENERAL_ID).name)
        assertEquals("custom edits", dao.rows.getValue(SeededDrillsPolicy.SEED_GENERAL_ID).perPhaseTargetsJson)
    }

    @Test
    fun v2MigrationDeletesAndriiMergesGeneralAndLeavesOthers() = runBlocking {
        val dao = FakeCustomDrillDao()
        val repo = CustomDrillRepository(dao)
        val edited = PerPhaseTargetsCodec.encode(oldB + ("knee_bend" to (130f to 160f)))
        dao.upsert(seedRow(edited, SeededDrillsPolicy.SEED_ANDRII_ID))
        dao.upsert(seedRow(PerPhaseTargetsCodec.encode(oldB), SeededDrillsPolicy.SEED_GENERAL_ID))
        dao.upsert(seedRow(PerPhaseTargetsCodec.encode(oldB), "custom_user_1"))

        SeededDrillsPolicy.retireAndriiSeed(repo)
        SeededDrillsPolicy.reseedBands(repo, oldB, newB)

        assertNull(dao.rows[SeededDrillsPolicy.SEED_ANDRII_ID])
        val g = PerPhaseTargetsCodec.parse(dao.rows.getValue(SeededDrillsPolicy.SEED_GENERAL_ID).perPhaseTargetsJson)
        assertEquals(newB, g)
        assertEquals(PerPhaseTargetsCodec.encode(oldB), dao.rows.getValue("custom_user_1").perPhaseTargetsJson)
    }

    @Test
    fun retireAndriiIsNoOpWhenAbsent() = runBlocking {
        val dao = FakeCustomDrillDao()
        SeededDrillsPolicy.retireAndriiSeed(CustomDrillRepository(dao))
        assertTrue(dao.rows.isEmpty())
    }

    // --- D3: reseed ---

    private fun pairs(b: Map<String, ClosedRange<Double>>) =
        b.mapValues { (_, r) -> r.start.toFloat() to r.endInclusive.toFloat() }

    // The Andrii-derived v1 defaults over ALL of FOREHAND_ANDRII's keys (incl. elbow_angle): `defaultBands()` iterates
    // DrillMetrics.ALL_KEYS, which no longer contains elbow_angle since key-frame sampling.
    private val oldB: Map<String, Pair<Float, Float>> = com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_ANDRII.metricStats
        .mapValues { (_, st) ->
            val spread = 2.0 * st.std
            fun r2(v: Double) = (kotlin.math.round(v * 100.0) / 100.0).toFloat()
            r2(st.mean - spread) to r2(st.mean + spread)
        }
    // v2-v4 migration tests are pinned to the v5 set (the default before key-frame sampling), not the moving current default.
    private val newB = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V5)

    private fun seedRow(json: String, id: String = SeededDrillsPolicy.SEED_GENERAL_ID) = CustomDrillEntity(
        drillType = id, name = "n", baseTemplate = id, createdAtMs = 1L,
        referenceType = "standard", perPhaseTargetsJson = json
    )

    private fun reseed(json: String): Map<String, Pair<Float, Float>>? =
        SeededDrillsPolicy.reseedBands(listOf(seedRow(json)), oldB, newB)
            .singleOrNull()?.let { PerPhaseTargetsCodec.parse(it.perPhaseTargetsJson) }

    @Test
    fun untouchedOldRowGetsAllSixNewBandsAndCoilRemoved() {
        val r = reseed(PerPhaseTargetsCodec.encode(oldB))!!
        assertEquals(newB.keys, r.keys)
        assertEquals(6, r.size)
        assertFalse("coil_ratio" in r)
        for ((k, v) in newB) assertEquals(v, r.getValue(k))
    }

    @Test
    fun onlyKneeEditedKeepsKneeAndReplacesRest() {
        val r = reseed(PerPhaseTargetsCodec.encode(oldB + ("knee_bend" to (131f to 159f))))!!
        assertEquals(131f to 159f, r.getValue("knee_bend"))
        for (k in newB.keys - "knee_bend") assertEquals(newB.getValue(k), r.getValue(k))
        assertFalse("coil_ratio" in r)
    }

    @Test
    fun fullyEditedRowIsUnchanged() {
        val edited = oldB.mapValues { (_, v) -> v.first + 1f to v.second + 1f }
        assertNull(reseed(PerPhaseTargetsCodec.encode(edited)))
    }

    @Test
    fun reserialisedOldRowStillRecognised() {
        // reversed key order + slightly different float rounding
        val json = org.json.JSONObject().also { o ->
            for ((k, v) in oldB.entries.reversed()) {
                o.put(k, org.json.JSONArray().put(v.first.toDouble() + 0.0004).put(v.second.toDouble() - 0.0004))
            }
        }.toString()
        val r = reseed(json)!!
        for ((k, v) in newB) assertEquals(v, r.getValue(k))
    }

    @Test
    fun blankedMetricStaysBlank() {
        val r = reseed(PerPhaseTargetsCodec.encode(oldB - "torso_lean"))!!
        assertFalse("torso_lean" in r)
        assertEquals(newB.getValue("elbow_angle"), r.getValue("elbow_angle"))
    }

    @Test
    fun missingRowsAreNeverResurrected() = runBlocking {
        val dao = FakeCustomDrillDao()
        SeededDrillsPolicy.reseedBands(CustomDrillRepository(dao), oldB, newB)
        assertTrue(dao.rows.isEmpty())
        assertFalse("coil_ratio" in PerPhaseTargetsCodec.parse(newJson()))
    }

    private fun newJson(): String = PerPhaseTargetsCodec.encode(newB)

    @Test
    fun shouldReseedOnlyWhenV2FlagUnset() {
        assertTrue(SeededDrillsPolicy.shouldReseed(v2FlagSet = false))
        assertFalse(SeededDrillsPolicy.shouldReseed(v2FlagSet = true))
    }

    // --- v3: bands re-derived after the vertical-rise vote ---

    private val v2B = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V2)

    private fun reseedV3(json: String): Map<String, Pair<Float, Float>>? =
        SeededDrillsPolicy.reseedBands(listOf(seedRow(json)), v2B, newB)
            .singleOrNull()?.let { PerPhaseTargetsCodec.parse(it.perPhaseTargetsJson) }

    @Test
    fun v3UntouchedV2RowMovesChangedMetricsAndKeepsOverrides() {
        val r = reseedV3(PerPhaseTargetsCodec.encode(v2B))!!
        for ((k, v) in newB) assertEquals(v, r.getValue(k))
        assertEquals(83.50f to 122.88f, r.getValue("elbow_angle"))
        assertEquals(18.6f to 46.6f, r.getValue("shoulder_angle"))
        // v4: protocolDefaultBands knee override is now 120-155 (was 130-160); a v2 row merged via the v6 defaults lands on v5 here
        assertEquals(120f to 155f, r.getValue("knee_bend"))
        assertFalse("coil_ratio" in r)
    }

    @Test
    fun v3UserEditedMetricStaysOthersMove() {
        val r = reseedV3(PerPhaseTargetsCodec.encode(v2B + ("torso_lean" to (28f to 40f))))!!
        assertEquals(28f to 40f, r.getValue("torso_lean"))
        assertEquals(newB.getValue("elbow_angle"), r.getValue("elbow_angle"))
        assertEquals(newB.getValue("stroke_speed"), r.getValue("stroke_speed"))
    }

    @Test
    fun v3EditWithinToleranceOfV2IsStillTreatedAsDefault() {
        val r = reseedV3(PerPhaseTargetsCodec.encode(v2B + ("stroke_speed" to (3.4405f to 6.2695f))))!!
        assertEquals(newB.getValue("stroke_speed"), r.getValue("stroke_speed"))
    }

    @Test
    fun v3AlreadyNewRowIsNotRewrittenAndFlagGate() {
        assertNull(reseedV3(PerPhaseTargetsCodec.encode(newB - "shoulder_angle" - "knee_bend")))
        assertTrue(SeededDrillsPolicy.shouldReseedV3(false))
        assertFalse(SeededDrillsPolicy.shouldReseedV3(true))
    }

    // --- v4: knee_bend 130-160 -> 120-155 only ---

    private val v3B = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V3)
    private val v3Knee = v3B.filterKeys { it == "knee_bend" }
    private val newKnee = newB.filterKeys { it == "knee_bend" }

    private fun reseedV4(json: String): Map<String, Pair<Float, Float>>? =
        SeededDrillsPolicy.reseedBands(listOf(seedRow(json)), v3Knee, newKnee)
            .singleOrNull()?.let { PerPhaseTargetsCodec.parse(it.perPhaseTargetsJson) }

    @Test
    fun v4UneditedKneeMovesAndNothingElseChanges() {
        val r = reseedV4(PerPhaseTargetsCodec.encode(v3B))!!
        assertEquals(120f to 155f, r.getValue("knee_bend"))
        for ((k, v) in v3B) if (k != "knee_bend") assertEquals(v, r.getValue(k))
        assertEquals(v3B.keys, r.keys)
    }

    @Test
    fun v4UserEditedKneeStays() {
        assertNull(reseedV4(PerPhaseTargetsCodec.encode(v3B + ("knee_bend" to (125f to 158f)))))
    }

    @Test
    fun v4FreshInstallGetsKneeDirectlyAndFlagGate() {
        assertEquals(120f to 155f, newB.getValue("knee_bend"))
        assertNull(reseedV4(PerPhaseTargetsCodec.encode(newB)))
        assertTrue(SeededDrillsPolicy.shouldReseedV4(false))
        assertFalse(SeededDrillsPolicy.shouldReseedV4(true))
    }

    // --- v5: key-frame bands (open-max lower-only keys) ---

    private val v5B = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V5)
    // v2-v5 migrations keep migrating towards the set they were written for (v6).
    private val curB = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V6)
    private val newKeys = curB.filterKeys { it == "elbow_windup" || it == "elbow_work" }
    private val inf = Float.POSITIVE_INFINITY

    private fun migrateV5(json: String): Map<String, Pair<Float, Float>> {
        val reseeded = SeededDrillsPolicy.reseedBands(listOf(seedRow(json)), v5B, curB).singleOrNull() ?: seedRow(json)
        val added = SeededDrillsPolicy.addMissingBands(listOf(reseeded), newKeys).singleOrNull() ?: reseeded
        return PerPhaseTargetsCodec.parse(added.perPhaseTargetsJson)
    }

    @Test
    fun v5UntouchedRowGetsNewBandsAddedKeysAndNoElbowAngle() {
        val r = migrateV5(PerPhaseTargetsCodec.encode(v5B))
        assertEquals(curB, r)
        assertFalse("elbow_angle" in r)
        assertEquals(150f to inf, r.getValue("elbow_windup"))
        assertEquals(70f to inf, r.getValue("elbow_work"))
        assertEquals(140f to 165f, r.getValue("knee_bend"))
        assertEquals(62f to 86f, r.getValue("shoulder_angle"))
    }

    @Test
    fun v5UserEditedShoulderPreserved() {
        val r = migrateV5(PerPhaseTargetsCodec.encode(v5B + ("shoulder_angle" to (20f to 50f))))
        assertEquals(20f to 50f, r.getValue("shoulder_angle"))
        assertEquals(curB.getValue("knee_bend"), r.getValue("knee_bend"))
    }

    @Test
    fun v5BlankedKneeStaysBlank() {
        val r = migrateV5(PerPhaseTargetsCodec.encode(v5B - "knee_bend"))
        assertFalse("knee_bend" in r)
    }

    @Test
    fun v5ExistingElbowWorkNotOverwrittenByAddMissing() {
        val json = PerPhaseTargetsCodec.encode(v5B + ("elbow_work" to (55f to inf)))
        val r = migrateV5(json)
        assertEquals(55f to inf, r.getValue("elbow_work"))
        assertEquals(150f to inf, r.getValue("elbow_windup"))
    }

    @Test
    fun v5FlagGateAndIdempotent() {
        assertTrue(SeededDrillsPolicy.shouldReseedV5(false))
        assertFalse(SeededDrillsPolicy.shouldReseedV5(true))
        val once = migrateV5(PerPhaseTargetsCodec.encode(v5B))
        assertEquals(once, migrateV5(PerPhaseTargetsCodec.encode(once)))
        val rows = listOf(seedRow(PerPhaseTargetsCodec.encode(curB)))
        assertTrue(SeededDrillsPolicy.reseedBands(rows, v5B, curB).isEmpty())
        assertTrue(SeededDrillsPolicy.addMissingBands(rows, newKeys).isEmpty())
    }

    @Test
    fun v5OpenMaxSurvivesJsonRoundTripInsideMigratedRow() {
        val reseeded = SeededDrillsPolicy.reseedBands(listOf(seedRow(PerPhaseTargetsCodec.encode(v5B))), v5B, curB).single()
        val added = SeededDrillsPolicy.addMissingBands(listOf(reseeded), newKeys).single()
        val arr = org.json.JSONObject(added.perPhaseTargetsJson).getJSONArray("elbow_windup")
        assertTrue(arr.isNull(1))
        assertEquals(inf, PerPhaseTargetsCodec.parse(added.perPhaseTargetsJson).getValue("elbow_windup").second)
    }

    @Test
    fun v5AddMissingOnlyTouchesSeedGeneralRow() {
        val other = seedRow(PerPhaseTargetsCodec.encode(v5B), "custom_user_1")
        assertTrue(SeededDrillsPolicy.addMissingBands(listOf(other), newKeys).isEmpty())
    }

    @Test
    fun v5DropKeysRemovesStaleElbowAngleUnconditionally() {
        val row = seedRow(PerPhaseTargetsCodec.encode(curB + ("elbow_angle" to (33f to 77f))))
        val out = SeededDrillsPolicy.dropKeys(listOf(row), setOf("elbow_angle")).single()
        val r = PerPhaseTargetsCodec.parse(out.perPhaseTargetsJson)
        assertFalse("elbow_angle" in r)
        assertEquals(curB, r)
        assertTrue(SeededDrillsPolicy.dropKeys(listOf(seedRow(PerPhaseTargetsCodec.encode(curB))), setOf("elbow_angle")).isEmpty())
        assertTrue(SeededDrillsPolicy.dropKeys(listOf(seedRow("{\"elbow_angle\":[1,2]}", "custom_user_1")), setOf("elbow_angle")).isEmpty())
    }

    @Test
    fun fullV2ToV5ChainFromV1EraRowEqualsApprovedSet() {
        val v2Old = oldB // Andrii defaults incl. elbow_angle
        val v2New = pairs(com.ttcoachai.shared.drill.ShippedBaselines.defaultBands())
        var row = seedRow(PerPhaseTargetsCodec.encode(v2Old))
        fun step(f: (List<CustomDrillEntity>) -> List<CustomDrillEntity>) { row = f(listOf(row)).singleOrNull() ?: row }
        // Same order/arguments as TTCoachApplication (v2, v3, v4 reseed to the current default; then v5 block).
        step { SeededDrillsPolicy.reseedBands(it, v2New, curB) }
        step { SeededDrillsPolicy.reseedBands(it, pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V2), curB) }
        step { SeededDrillsPolicy.reseedBands(it, v3Knee, curB.filterKeys { k -> k == "knee_bend" }) }
        step { SeededDrillsPolicy.reseedBands(it, v5B, curB) }
        step { SeededDrillsPolicy.dropKeys(it, setOf("elbow_angle")) }
        step { SeededDrillsPolicy.addMissingBands(it, newKeys) }
        assertEquals(curB, PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson))
    }

    // --- I1: v5 migration covers every custom_* row ---

    private val allOld = listOf(
        v5B,
        pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V3),
        pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V2)
    )

    private fun migrateAll(rows: List<CustomDrillEntity>) =
        SeededDrillsPolicy.migrateKeyFrameV5(rows, curB, allOld, setOf("elbow_angle"), setOf("elbow_windup", "elbow_work"))

    @Test
    fun v5CloneWithOldDefaultsIsMigrated() {
        val out = migrateAll(listOf(seedRow(PerPhaseTargetsCodec.encode(v5B), "custom_1700000000"))).single()
        assertEquals(curB, PerPhaseTargetsCodec.parse(out.perPhaseTargetsJson))
    }

    @Test
    fun v5CloneWithEditedShoulderKeepsShoulderOnly() {
        val json = PerPhaseTargetsCodec.encode(v5B + ("shoulder_angle" to (20f to 50f)))
        val r = PerPhaseTargetsCodec.parse(migrateAll(listOf(seedRow(json, "custom_2"))).single().perPhaseTargetsJson)
        assertEquals(20f to 50f, r.getValue("shoulder_angle"))
        assertEquals(curB.getValue("knee_bend"), r.getValue("knee_bend"))
        assertFalse("elbow_angle" in r)
        assertTrue("elbow_windup" in r && "elbow_work" in r)
    }

    @Test
    fun v5CommunityCopyIsMigratedAndNonCustomIdsIgnored() {
        val community = seedRow(PerPhaseTargetsCodec.encode(v5B), "custom_1700000999").copy(sharedCommunityId = "c1")
        val builtin = seedRow(PerPhaseTargetsCodec.encode(v5B), "forehand_drive")
        val out = migrateAll(listOf(community, builtin))
        assertEquals(listOf("custom_1700000999"), out.map { it.drillType })
    }

    @Test
    fun v5MigrationIsIdempotentAndWritesOnlyChangedRows() = runBlocking {
        val dao = FakeCustomDrillDao()
        val repo = CustomDrillRepository(dao)
        repo.save(seedRow(PerPhaseTargetsCodec.encode(v5B), "custom_a"))
        repo.save(seedRow(PerPhaseTargetsCodec.encode(curB), "custom_b"))
        val addedKeys = setOf("elbow_windup", "elbow_work")
        SeededDrillsPolicy.migrateKeyFrameV5(repo, curB, allOld, setOf("elbow_angle"), addedKeys)
        assertEquals(curB, PerPhaseTargetsCodec.parse(repo.get("custom_a")!!.perPhaseTargetsJson))
        assertTrue(migrateAll(repo.getAll()).isEmpty())
    }

    // --- General drill moves to whole-stroke measurement; lesson drill removed ---

    private val sb = com.ttcoachai.shared.drill.ShippedBaselines
    private val profiles = com.ttcoachai.shared.drill.MovementProfile
    private val v6B = curB
    private val v7B = pairs(sb.FOREHAND_PROTOCOL_BANDS_V7)
    private val topspinB = pairs(sb.protocolDefaultBands())

    private fun general(bands: Map<String, Pair<Float, Float>>, id: String = SeededDrillsPolicy.SEED_GENERAL_ID) =
        seedRow(PerPhaseTargetsCodec.encode(bands), id).copy(movementProfile = profiles.GENERAL)

    private fun upgrade(row: CustomDrillEntity) =
        SeededDrillsPolicy.upgradeGeneralToWholeStroke(listOf(row), topspinB, v6B).singleOrNull() ?: row

    /** What the whole-stroke upgrade alone leaves of a V6 row: the arm bands, moved later by the v9 step. */
    private val v6Kept = v6B.filterKeys {
        it in setOf("shoulder_angle", "elbow_windup", "elbow_work", "follow_through_angle_2d")
    }

    private fun bandsOf(row: CustomDrillEntity) = PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson)

    @Test
    fun defaultGeneralRowMovesToNewSetAndProfile() {
        val out = upgrade(general(v6B))
        assertEquals(profiles.WHOLE_STROKE, out.movementProfile)
        assertEquals(topspinB + v6Kept, bandsOf(out))
    }

    @Test
    fun editedKneeIsReplacedButOtherEditsAndFieldsStay() {
        val row = general(v6B + ("knee_bend" to (100f to 110f)) + ("shoulder_angle" to (20f to 50f)))
            .copy(name = "Mine", focusCsv = "LEGS", referenceType = "baseline", strictnessX = 1.5f)
        val out = upgrade(row)
        assertEquals(topspinB.getValue("knee_bend"), bandsOf(out).getValue("knee_bend"))
        assertEquals(20f to 50f, bandsOf(out).getValue("shoulder_angle"))
        assertEquals(
            row.copy(perPhaseTargetsJson = out.perPhaseTargetsJson, movementProfile = profiles.WHOLE_STROKE),
            out
        )
    }

    @Test
    fun blankedKneeAndLeanStayBlank() {
        val out = upgrade(general(v6B - "knee_bend" - "torso_lean"))
        assertFalse("knee_bend" in bandsOf(out))
        assertFalse("torso_lean" in bandsOf(out))
        assertEquals(profiles.WHOLE_STROKE, out.movementProfile)
    }

    @Test
    fun editedStrokeSpeedIsKept() {
        val out = upgrade(general(v6B + ("stroke_speed" to (2f to 9f))))
        assertEquals(2f to 9f, bandsOf(out).getValue("stroke_speed"))
    }

    @Test
    fun upgradeAddsTheShoulderTurnMinimum() {
        val out = upgrade(general(v6B))
        assertEquals(59f to Float.POSITIVE_INFINITY, bandsOf(out).getValue("shoulder_turn"))
    }

    @Test
    fun upgradeKeepsAUserShoulderTurn() {
        val out = upgrade(general(v6B + ("shoulder_turn" to (20f to Float.POSITIVE_INFINITY))))
        assertEquals(20f to Float.POSITIVE_INFINITY, bandsOf(out).getValue("shoulder_turn"))
    }

    @Test
    fun userEditedOldRowKeepsItsEditsThroughTheWholeChain() {
        val out = fullChain(general(v5B + ("shoulder_angle" to (20f to 50f)) + ("follow_through_angle_2d" to (60f to 70f))))
        assertEquals(
            topspinB + ("shoulder_angle" to (20f to 50f)) + ("follow_through_angle_2d" to (60f to 70f)) -
                "stroke_speed",
            bandsOf(out)
        )
    }

    @Test
    fun cloneIsNotUpgraded() {
        val clone = general(v6B, "custom_1700000000")
        assertTrue(SeededDrillsPolicy.upgradeGeneralToWholeStroke(listOf(clone), v7B, v6B).isEmpty())
    }

    @Test
    fun secondRunIsNoOp() {
        val once = upgrade(general(v6B + ("knee_bend" to (100f to 110f))))
        val editedAfter = once.copy(perPhaseTargetsJson = PerPhaseTargetsCodec.encode(v7B + ("knee_bend" to (90f to 99f))))
        assertTrue(SeededDrillsPolicy.upgradeGeneralToWholeStroke(listOf(once, editedAfter), v7B, v6B).isEmpty())
    }

    /** Same order and arguments as TTCoachApplication. */
    private fun fullChain(start: CustomDrillEntity): CustomDrillEntity {
        var row = start
        fun step(f: (List<CustomDrillEntity>) -> List<CustomDrillEntity>) { row = f(listOf(row)).singleOrNull() ?: row }
        step { SeededDrillsPolicy.reseedBands(it, pairs(sb.defaultBands()), v6B) }
        step { SeededDrillsPolicy.reseedBands(it, pairs(sb.FOREHAND_PROTOCOL_BANDS_V2), v6B) }
        step {
            SeededDrillsPolicy.reseedBands(
                it,
                pairs(sb.FOREHAND_PROTOCOL_BANDS_V3).filterKeys { k -> k == "knee_bend" },
                v6B.filterKeys { k -> k == "knee_bend" }
            )
        }
        step {
            SeededDrillsPolicy.migrateKeyFrameV5(
                it, v6B, allOld, setOf("elbow_angle"), setOf("elbow_windup", "elbow_work")
            )
        }
        step { SeededDrillsPolicy.upgradeGeneralToWholeStroke(it, topspinB, v6B) }
        step { SeededDrillsPolicy.moveTopspinToLessonBands(it, v7B, topspinB) }
        return row
    }

    @Test
    fun fullChainFromOldEraRowsEndsAtTheNewSet() {
        for (old in listOf(oldB, v2B, v3B, v5B, v6B)) {
            val out = fullChain(general(old))
            assertEquals(topspinB, bandsOf(out))
            assertEquals(profiles.WHOLE_STROKE, out.movementProfile)
        }
    }

    @Test
    fun freshRowPassesThroughTheWholeChainUnchanged() {
        val fresh = SeededDrillsPolicy.buildSeedEntities(names, 1L, PerPhaseTargetsCodec.encode(topspinB)).single()
        val out = fullChain(fresh)
        assertEquals(fresh, out)
    }

    // --- the topspin norm comes from lessons (seeded_drills_v9) ---

    private fun wholeStroke(bands: Map<String, Pair<Float, Float>>, id: String = SeededDrillsPolicy.SEED_GENERAL_ID) =
        general(bands, id).copy(movementProfile = profiles.WHOLE_STROKE)

    private fun toLessons(vararg rows: CustomDrillEntity) =
        SeededDrillsPolicy.moveTopspinToLessonBands(rows.toList(), v7B, topspinB)

    @Test
    fun wholeStrokeV7RowEndsAtTheLessonBands() {
        assertEquals(topspinB, bandsOf(toLessons(wholeStroke(v7B)).single()))
        assertEquals(topspinB, bandsOf(fullChain(wholeStroke(v7B))))
    }

    @Test
    fun editedBandStaysAndBlankStaysBlank() {
        val row = wholeStroke(v7B + ("elbow_windup" to (140f to Float.POSITIVE_INFINITY)) - "torso_lean")
        assertEquals(
            topspinB + ("elbow_windup" to (140f to Float.POSITIVE_INFINITY)) - "torso_lean",
            bandsOf(toLessons(row).single())
        )
    }

    @Test
    fun wholeStrokeCloneMovesAndGeneralProfileCloneDoesNot() {
        val clone = wholeStroke(v7B, "custom_1").copy(baseTemplate = SeededDrillsPolicy.SEED_GENERAL_ID)
        val oldClone = general(v7B, "custom_2").copy(baseTemplate = SeededDrillsPolicy.SEED_GENERAL_ID)
        val out = toLessons(clone, oldClone).single()
        assertEquals(clone.copy(perPhaseTargetsJson = out.perPhaseTargetsJson), out)
        assertEquals(topspinB, bandsOf(out))
    }

    @Test
    fun driveRowsAndTheirClonesAreNotMoved() {
        val rows = listOf(SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID, SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID)
            .flatMap { listOf(wholeStroke(v7B, it), wholeStroke(v7B, "custom_9").copy(baseTemplate = it)) }
        assertTrue(toLessons(*rows.toTypedArray()).isEmpty())
    }

    @Test
    fun lessonBandsAreWrittenOnceAndOnlyToChangedRows() = runBlocking {
        val dao = FakeCustomDrillDao()
        val repo = CustomDrillRepository(dao)
        repo.save(wholeStroke(v7B))
        repo.save(wholeStroke(v7B, "custom_1").copy(baseTemplate = SeededDrillsPolicy.SEED_GENERAL_ID))
        repo.save(general(v7B, "custom_2").copy(baseTemplate = SeededDrillsPolicy.SEED_GENERAL_ID))
        SeededDrillsPolicy.moveTopspinToLessonBands(repo, v7B, topspinB)
        assertEquals(topspinB, bandsOf(repo.get(SeededDrillsPolicy.SEED_GENERAL_ID)!!))
        assertEquals(topspinB, bandsOf(repo.get("custom_1")!!))
        assertEquals(v7B, bandsOf(repo.get("custom_2")!!))
        assertTrue(toLessons(*repo.getAll().toTypedArray()).isEmpty())
    }

    // --- narrow built-in bands (seeded_drills_v13) ---

    private val open = Float.POSITIVE_INFINITY

    private fun atLeast(vararg minimums: Float) = minimums.map { it to open }

    private fun v7And(key: String, vararg more: Pair<Float, Float>) = key to (listOf(v7B.getValue(key)) + more)

    /** id to (every earlier default of each key, current default set). */
    private val narrowMoves by lazy { listOf(
        Triple(
            SeededDrillsPolicy.SEED_GENERAL_ID,
            mapOf(
                "knee_bend" to listOf(97f to 148f, 103f to 119f, 100f to 114f),
                "torso_lean" to listOf(-1f to 17f, -1f to 23f, 8f to 18f, 9f to 15f),
                "shoulder_angle" to listOf(61f to 125f, 50f to 125f, 83f to 103f, 91f to 103f),
                "elbow_windup" to atLeast(129f, 170f),
                "elbow_work" to atLeast(10f, 58f),
                "follow_through_angle_2d" to listOf(89f to 137f, 20f to 137f, 99f to 116f, 99f to 114f),
                "shoulder_turn" to atLeast(27f, 61f),
            ),
            topspinB
        ),
        Triple(
            SeededDrillsPolicy.SEED_TOPSPIN_BIG_SWING_ID,
            mapOf(
                v7And("knee_bend"),
                v7And("torso_lean", 34f to 41f),
                v7And("shoulder_angle"),
                v7And("elbow_windup", 130f to open, 138f to open),
                v7And("elbow_work", 50f to open, 58f to open),
                v7And("follow_through_angle_2d", 71f to 79f),
                v7And("shoulder_turn"),
            ),
            pairs(sb.FOREHAND_TOPSPIN_BIG_SWING_BANDS)
        ),
        Triple(
            SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID,
            mapOf(
                "shoulder_angle" to listOf(54f to 73f),
                "knee_bend" to listOf(123f to 134f, 121f to 138f, 124f to 135f),
                "follow_through_angle_2d" to listOf(98f to 113f, 101f to 108f),
                "torso_lean" to listOf(8f to 29f),
                "elbow_windup" to atLeast(153f, 145f),
                "elbow_work" to atLeast(50f, 40f),
                "shoulder_turn" to atLeast(17f),
            ),
            pairs(sb.FOREHAND_DRIVE_LOW_ARM_BANDS)
        ),
        Triple(
            SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID,
            mapOf(
                "shoulder_angle" to listOf(81f to 99f, 80f to 101f, 86f to 92f),
                "knee_bend" to listOf(109f to 122f, 104f to 123f, 112f to 119f),
                "follow_through_angle_2d" to listOf(104f to 118f, 107f to 114f),
                "torso_lean" to listOf(14f to 21f),
                "elbow_windup" to atLeast(156f, 164f),
                "elbow_work" to atLeast(43f, 53f),
                "shoulder_turn" to atLeast(35f, 52f),
            ),
            pairs(sb.FOREHAND_DRIVE_HIGH_ARM_BANDS)
        ),
    ) }

    /** The n-th earlier default of each key, the last one where a key has fewer. */
    private fun earlierSets(earlier: Map<String, List<Pair<Float, Float>>>) =
        (0 until earlier.values.maxOf { it.size }).map { n ->
            earlier.mapValues { (_, bands) -> bands[minOf(n, bands.lastIndex)] }
        }

    @Test
    fun everyEarlierDefaultOfAllFourDrillsAndClonesMoves() {
        for ((id, earlier, now) in narrowMoves) {
            assertEquals(id, now.keys, earlier.keys)
            for (before in earlierSets(earlier)) {
                val row = wholeStroke(before, id)
                val clone = wholeStroke(before, "custom_1").copy(baseTemplate = id)
                val out = SeededDrillsPolicy.moveBuiltInsToNarrowBands(listOf(row, clone))
                assertEquals(id, listOf(id, "custom_1"), out.map { it.drillType })
                for (moved in out) assertEquals(id, now, bandsOf(moved))
                assertTrue(id, SeededDrillsPolicy.moveBuiltInsToNarrowBands(out).isEmpty())
            }
        }
    }

    /** A row may hold bands of different builds: each key moves on its own. */
    @Test
    fun narrowMoveTakesEachKeyOnItsOwn() {
        for ((id, earlier, now) in narrowMoves) {
            val mixed = earlier.entries.mapIndexed { i, (key, bands) -> key to bands[i % bands.size] }.toMap()
            val out = SeededDrillsPolicy.moveBuiltInsToNarrowBands(listOf(wholeStroke(mixed, id))).single()
            assertEquals(id, now, bandsOf(out))
        }
    }

    @Test
    fun narrowMoveKeepsEditedAndBlankedBands() {
        for ((id, earlier, now) in narrowMoves) {
            val edited = "shoulder_angle" to (1f to 2f)
            val blanked = "knee_bend"
            val row = wholeStroke(earlierSets(earlier).first() + edited - blanked, id)
            val out = SeededDrillsPolicy.moveBuiltInsToNarrowBands(listOf(row)).single()
            assertEquals(id, now + edited - blanked, bandsOf(out))
        }
    }

    @Test
    fun narrowMoveLeavesGeneralProfileClonesOtherDrillsAndFreshRowsAlone() {
        for ((id, earlier, now) in narrowMoves) {
            val before = earlierSets(earlier).first()
            val rows = listOf(
                general(before, "custom_2").copy(baseTemplate = id),
                wholeStroke(before, "custom_3"),
                wholeStroke(now, id),
            )
            assertTrue(id, SeededDrillsPolicy.moveBuiltInsToNarrowBands(rows).isEmpty())
        }
    }

    /** The bands of the builds that used the 80% rule. */
    private val eightyPercentBands by lazy { mapOf(
        SeededDrillsPolicy.SEED_GENERAL_ID to mapOf(
            "shoulder_angle" to (83f to 103f), "follow_through_angle_2d" to (99f to 116f),
            "elbow_windup" to (170f to open), "elbow_work" to (58f to open), "torso_lean" to (8f to 18f),
            "knee_bend" to (103f to 119f), "shoulder_turn" to (59f to open),
        ),
        SeededDrillsPolicy.SEED_TOPSPIN_BIG_SWING_ID to mapOf(
            "shoulder_angle" to (63f to 76f), "follow_through_angle_2d" to (71f to 79f),
            "elbow_windup" to (138f to open), "elbow_work" to (58f to open), "torso_lean" to (34f to 41f),
            "knee_bend" to (126f to 137f), "shoulder_turn" to (51f to open),
        ),
        SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID to mapOf(
            "shoulder_angle" to (62f to 70f), "follow_through_angle_2d" to (101f to 108f),
            "elbow_windup" to (152f to open), "elbow_work" to (49f to open), "torso_lean" to (15f to 22f),
            "knee_bend" to (124f to 135f), "shoulder_turn" to (32f to open),
        ),
        SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID to mapOf(
            "shoulder_angle" to (86f to 92f), "follow_through_angle_2d" to (107f to 114f),
            "elbow_windup" to (164f to open), "elbow_work" to (53f to open), "torso_lean" to (13f to 20f),
            "knee_bend" to (112f to 119f), "shoulder_turn" to (52f to open),
        ),
    ) }

    @Test
    fun rowsWithTheEightyPercentBandsMoveToTheCurrentOnes() {
        val rows = narrowMoves.map { (id, _, _) -> wholeStroke(eightyPercentBands.getValue(id), id) }
        val out = SeededDrillsPolicy.moveBuiltInsToNarrowBands(rows)
        assertEquals(narrowMoves.map { it.first }, out.map { it.drillType })
        for ((row, move) in out.zip(narrowMoves)) assertEquals(row.drillType, move.third, bandsOf(row))
        assertTrue(SeededDrillsPolicy.moveBuiltInsToNarrowBands(out).isEmpty())
    }

    @Test
    fun narrowMoveIsSavedToTheRepository() = runBlocking {
        val dao = FakeCustomDrillDao()
        val repo = CustomDrillRepository(dao)
        for ((id, earlier, _) in narrowMoves) repo.save(wholeStroke(earlierSets(earlier).last(), id))
        SeededDrillsPolicy.moveBuiltInsToNarrowBands(repo)
        for ((id, _, now) in narrowMoves) assertEquals(id, now, bandsOf(repo.get(id)!!))
        assertTrue(SeededDrillsPolicy.moveBuiltInsToNarrowBands(repo.getAll()).isEmpty())
    }

    // --- the short-swing topspin (seeded_drills_v13) ---

    private val shortSwing = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_TOPSPIN_SHORT_SWING_BANDS)
    private val shortSwingId = SeededDrillsPolicy.SEED_TOPSPIN_SHORT_SWING_ID

    private suspend fun seedShortSwing(repo: CustomDrillRepository, nowMs: Long = 5000L) =
        SeededDrillsPolicy.seedTopspinShortSwing(repo, "Short", nowMs, PerPhaseTargetsCodec.encode(shortSwing))

    @Test fun shortSwingRowIsAStandardWholeStrokeDrillWithItsOwnBands() = runBlocking {
        val dao = FakeCustomDrillDao()
        seedShortSwing(CustomDrillRepository(dao))
        val row = dao.rows.values.single()
        assertEquals("custom_seed_forehand_topspin_short_swing", row.drillType)
        assertEquals("Short", row.name)
        assertEquals(row.drillType, row.baseTemplate)
        assertEquals("standard", row.referenceType)
        assertEquals(profiles.WHOLE_STROKE, row.movementProfile)
        assertEquals(shortSwing, bandsOf(row))
    }

    @Test fun shortSwingRowSortsRightUnderTheBigSwing() = runBlocking {
        val dao = FakeCustomDrillDao()
        dao.upsert(seedRow("{}").copy(createdAtMs = 3000L))
        val repo = CustomDrillRepository(dao)
        seedBigSwing(repo, nowMs = 9000L)
        seedShortSwing(repo, nowMs = 9000L)
        assertEquals(2996L, dao.rows.getValue(shortSwingId).createdAtMs)
    }

    @Test fun shortSwingStaysUnderTheBigSwingWithoutGeneral() = runBlocking {
        val dao = FakeCustomDrillDao()
        val repo = CustomDrillRepository(dao)
        seedBigSwing(repo, nowMs = 9000L)
        seedShortSwing(repo, nowMs = 9000L)
        assertTrue(dao.rows.getValue(shortSwingId).createdAtMs < dao.rows.getValue(bigSwingId).createdAtMs)
    }

    @Test fun shortSwingSeedingKeepsAnExistingRow() = runBlocking {
        val dao = FakeCustomDrillDao()
        val row = seedRow("{}", shortSwingId).copy(name = "Edited")
        dao.upsert(row)
        seedShortSwing(CustomDrillRepository(dao))
        assertEquals(row, dao.rows.getValue(shortSwingId))
    }

    @Test
    fun retireRemovedSeedsDeletesOnlyThoseRows() = runBlocking {
        val dao = FakeCustomDrillDao()
        dao.upsert(seedRow("{}", SeededDrillsPolicy.SEED_ROSARIO_ID).copy(name = "Edited"))
        dao.upsert(seedRow("{}", "custom_seed_forehand_drive").copy(name = "Edited"))
        dao.upsert(seedRow("{}", SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID))
        dao.upsert(seedRow("{}", "custom_1700000000"))
        val repo = CustomDrillRepository(dao)
        SeededDrillsPolicy.retireRemovedSeeds(repo)
        SeededDrillsPolicy.retireRemovedSeeds(repo)
        assertEquals(setOf(SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID, "custom_1700000000"), dao.rows.keys)
    }

    // --- the two forehand drive drills (seeded_drills_v8) ---

    private val low = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS)
    private val high = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS)

    private suspend fun seedDrives(repo: CustomDrillRepository, nowMs: Long = 5000L) =
        SeededDrillsPolicy.seedDrives(
            repo, "Low", "High", nowMs, PerPhaseTargetsCodec.encode(low), PerPhaseTargetsCodec.encode(high)
        )

    @Test fun laterRowsAreSeededOnceOrIntoAnEmptyTable() {
        assertTrue(SeededDrillsPolicy.shouldSeedOnce(flagSet = false, tableWasEmpty = false))
        assertTrue(SeededDrillsPolicy.shouldSeedOnce(flagSet = false, tableWasEmpty = true))
        assertTrue(SeededDrillsPolicy.shouldSeedOnce(flagSet = true, tableWasEmpty = true))
        assertFalse(SeededDrillsPolicy.shouldSeedOnce(flagSet = true, tableWasEmpty = false))
    }

    @Test fun driveRowsAreStandardWholeStrokeDrillsWithTheirOwnBands() = runBlocking {
        val dao = FakeCustomDrillDao()
        seedDrives(CustomDrillRepository(dao))
        assertEquals(setOf("custom_seed_forehand_drive_low", "custom_seed_forehand_drive_high"), dao.rows.keys)
        for ((id, name, bands) in listOf(
            Triple("custom_seed_forehand_drive_low", "Low", low),
            Triple("custom_seed_forehand_drive_high", "High", high)
        )) {
            val row = dao.rows.getValue(id)
            assertEquals(name, row.name)
            assertEquals(id, row.baseTemplate)
            assertEquals("standard", row.referenceType)
            assertEquals(profiles.WHOLE_STROKE, row.movementProfile)
            assertEquals(bands, PerPhaseTargetsCodec.parse(row.perPhaseTargetsJson))
        }
    }

    /** The list is newest first: General, then the lower arm, then the higher arm. */
    @Test fun driveRowsSortRightBelowGeneralLowThenHigh() = runBlocking {
        val dao = FakeCustomDrillDao()
        dao.upsert(seedRow("{}").copy(createdAtMs = 3000L))
        seedDrives(CustomDrillRepository(dao), nowMs = 9000L)
        assertEquals(2999L, dao.rows.getValue(SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID).createdAtMs)
        assertEquals(2998L, dao.rows.getValue(SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID).createdAtMs)
    }

    @Test fun driveRowsKeepLowAboveHighWithoutGeneral() = runBlocking {
        val dao = FakeCustomDrillDao()
        seedDrives(CustomDrillRepository(dao), nowMs = 9000L)
        assertEquals(9000L, dao.rows.getValue(SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID).createdAtMs)
        assertEquals(8999L, dao.rows.getValue(SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID).createdAtMs)
    }

    @Test fun driveSeedingKeepsAnExistingRow() = runBlocking {
        val dao = FakeCustomDrillDao()
        dao.upsert(seedRow("{}", SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID).copy(name = "Edited"))
        seedDrives(CustomDrillRepository(dao))
        assertEquals("Edited", dao.rows.getValue(SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID).name)
        assertEquals("High", dao.rows.getValue(SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID).name)
    }

    /** Migrations aimed at General alone never touch the drive rows. */
    @Test fun generalMigrationsLeaveTheDriveRowsAlone() {
        for (id in listOf(SeededDrillsPolicy.SEED_DRIVE_LOW_ARM_ID, SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID)) {
            val row = seedRow(PerPhaseTargetsCodec.encode(low), id)
            assertTrue(SeededDrillsPolicy.reseedBands(listOf(row), low, curB).isEmpty())
            assertTrue(SeededDrillsPolicy.upgradeGeneralToWholeStroke(listOf(row), v7B, v6B).isEmpty())
        }
    }

    // --- the owner's big-swing topspin (seeded_drills_v10) ---

    private val bigSwing = pairs(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS)
    private val bigSwingId = SeededDrillsPolicy.SEED_TOPSPIN_BIG_SWING_ID

    private suspend fun seedBigSwing(repo: CustomDrillRepository, nowMs: Long = 5000L) =
        SeededDrillsPolicy.seedTopspinBigSwing(repo, "Big", nowMs, PerPhaseTargetsCodec.encode(bigSwing))

    @Test fun bigSwingRowIsAStandardWholeStrokeDrillWithItsOwnBands() = runBlocking {
        val dao = FakeCustomDrillDao()
        seedBigSwing(CustomDrillRepository(dao))
        val row = dao.rows.values.single()
        assertEquals("custom_seed_forehand_topspin_big_swing", row.drillType)
        assertEquals("Big", row.name)
        assertEquals(row.drillType, row.baseTemplate)
        assertEquals("standard", row.referenceType)
        assertEquals(profiles.WHOLE_STROKE, row.movementProfile)
        assertEquals(bigSwing, bandsOf(row))
        assertEquals(5000L, row.createdAtMs)
    }

    @Test fun bigSwingRowSortsBelowTheHigherArmDrive() = runBlocking {
        val dao = FakeCustomDrillDao()
        dao.upsert(seedRow("{}").copy(createdAtMs = 3000L))
        val repo = CustomDrillRepository(dao)
        seedDrives(repo, nowMs = 9000L)
        seedBigSwing(repo, nowMs = 9000L)
        assertEquals(2997L, dao.rows.getValue(bigSwingId).createdAtMs)
        assertTrue(
            dao.rows.getValue(bigSwingId).createdAtMs <
                dao.rows.getValue(SeededDrillsPolicy.SEED_DRIVE_HIGH_ARM_ID).createdAtMs
        )
    }

    @Test fun bigSwingSeedingKeepsAnExistingRow() = runBlocking {
        val dao = FakeCustomDrillDao()
        val row = seedRow("{}", bigSwingId).copy(name = "Edited")
        dao.upsert(row)
        seedBigSwing(CustomDrillRepository(dao))
        assertEquals(row, dao.rows.getValue(bigSwingId))
    }

    /** A row of an earlier build holds v7 numbers, but it is not the General drill: no General migration moves it. */
    @Test fun generalMigrationsLeaveTheBigSwingRowAndItsCloneAlone() {
        val row = wholeStroke(v7B, bigSwingId)
        val rows = listOf(row, row.copy(drillType = "custom_1", name = "Forehand Drive General"))
        assertTrue(toLessons(*rows.toTypedArray()).isEmpty())
        assertTrue(SeededDrillsPolicy.reseedBands(rows, v7B, topspinB).isEmpty())
        assertTrue(SeededDrillsPolicy.dropKeys(rows, setOf("knee_bend")).isEmpty())
        assertTrue(SeededDrillsPolicy.addMissingBands(rows, mapOf("stroke_speed" to (1f to 2f))).isEmpty())
        assertTrue(SeededDrillsPolicy.upgradeGeneralToWholeStroke(rows, topspinB, v6B).isEmpty())
        assertTrue(SeededDrillsPolicy.renameGeneralToTopspin(rows, "Forehand Topspin").isEmpty())
    }

    // --- General is the topspin drill: default names are renamed, the player's own name stays ---

    private fun named(name: String, id: String = SeededDrillsPolicy.SEED_GENERAL_ID) =
        seedRow("{}", id).copy(name = name)

    @Test fun defaultGeneralNamesBecomeTopspin() {
        for (old in listOf("Forehand Drive General", "Накат справа General", "Forehand Topspin", "Топспін справа")) {
            val out = SeededDrillsPolicy.renameGeneralToTopspin(listOf(named(old)), "Топспін справа, низька стійка")
            assertEquals(old, listOf(named("Топспін справа, низька стійка")), out)
        }
    }

    @Test fun ownNamesAndOtherRowsAreNotRenamed() {
        val rows = listOf(
            named("My forehand"),
            named("forehand drive general"),
            named("Forehand Topspin, low stance"),
            named("Forehand Topspin", "custom_1700000000"),
        )
        assertTrue(SeededDrillsPolicy.renameGeneralToTopspin(rows, "Forehand Topspin, low stance").isEmpty())
    }

    @Test fun renameIsSavedOnceAndKeepsTheRestOfTheRow() = runBlocking {
        val dao = FakeCustomDrillDao()
        val row = seedRow("{\"knee_bend\":[1,2]}").copy(name = "Forehand Drive General", createdAtMs = 42L)
        dao.upsert(row)
        val repo = CustomDrillRepository(dao)
        SeededDrillsPolicy.renameGeneralToTopspin(repo, "Forehand Topspin, low stance")
        SeededDrillsPolicy.renameGeneralToTopspin(repo, "Forehand Topspin, low stance")
        assertEquals(row.copy(name = "Forehand Topspin, low stance"), dao.rows.getValue(SeededDrillsPolicy.SEED_GENERAL_ID))
    }
}
