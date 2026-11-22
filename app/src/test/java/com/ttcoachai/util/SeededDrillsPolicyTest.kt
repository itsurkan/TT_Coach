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
        assertEquals("general", general.movementProfile)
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

    private val oldB = pairs(com.ttcoachai.shared.drill.ShippedBaselines.defaultBands())
    private val newB = pairs(com.ttcoachai.shared.drill.ShippedBaselines.protocolDefaultBands())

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
        // v4: protocolDefaultBands knee override is now 120-155 (was 130-160); a v2 row merged via the current defaults lands there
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
}
