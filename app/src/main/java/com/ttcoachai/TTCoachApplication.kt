/*
 * AI Coach for Table Tennis
 * Application Class - Handles app-wide initialization including locale
 */

package com.ttcoachai

import android.app.Application
import android.content.Context
import android.util.Log
import com.ttcoachai.managers.SettingsManager
import com.ttcoachai.managers.CloudSyncManager
import com.ttcoachai.core.logging.providers.LocalFileLogger
import com.ttcoachai.work.PoseUploadQueue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow

import androidx.appcompat.app.AppCompatDelegate

class TTCoachApplication : Application() {
    
    val settingsManager: SettingsManager by lazy { SettingsManager(this) }
    val authRepository: com.ttcoachai.repository.AuthRepository by lazy { 
        com.ttcoachai.repository.AuthRepository(this) 
    }
    
    val database: com.ttcoachai.db.AppDatabase by lazy { 
        com.ttcoachai.db.AppDatabase.getDatabase(this) 
    }
    
    // Cloud sync manager for Firestore operations
    val cloudSyncManager: CloudSyncManager by lazy {
        CloudSyncManager(
            settingsManager = settingsManager,
            trainingRepository = com.ttcoachai.repository.TrainingRepository(trainingDao = database.trainingDao()),
            progressRepository = com.ttcoachai.repository.ProgressRepository(progressDao = database.progressDao())
        )
    }

    val sessionAnalyticsRecorder: com.ttcoachai.managers.SessionAnalyticsRecorder by lazy {
        com.ttcoachai.managers.SessionAnalyticsRecorder(database.sessionAnalyticsDao())
    }

    // One-shot signal: set by TrainingActivity's async save-completion callback, consumed by
    // MainActivity to navigate to SessionReviewFragment exactly once. See
    // docs/superpowers/specs/2026-07-03-finish-to-session-summary-flow-design.md.
    val pendingReviewSessionId = MutableStateFlow<String?>(null)

    /** App-scoped coroutine scope that outlives any single Activity's lifecycleScope. Used by
     *  TrainingActivity.stopTraining to finalize + upload-enqueue the pose recording so that
     *  sequence survives finish()/onDestroy tearing down the activity's own lifecycleScope. */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        // Apply the saved interface language. AppCompat owns locale application from here on
        // (it re-creates every AppCompatActivity when the locale changes, which a manual
        // attachBaseContext override cannot do). On API < 33 this is the documented way to
        // restore per-app locales without `autoStoreLocales` — our SharedPreferences value
        // stays the single source of truth.
        LocaleHelper.applyStoredLocale(settingsManager.getLanguageCode())

        // Enable Material 3 Dynamic Colors (apply as early as possible)
        // com.google.android.material.color.DynamicColors.applyToActivitiesIfAvailable(this)

        // Set theme mode from settings
        AppCompatDelegate.setDefaultNightMode(settingsManager.getNightMode())

        // Seed built-in forehand drills as editable custom drills (docs/superpowers/specs/
        // 2026-07-27-no-calibration-shipped-baseline-design.md §2) — first run, or after any
        // destructive-migration DB wipe. Runs on applicationScope (IO) since it touches Room.
        applicationScope.launch(Dispatchers.IO) {
            val repo = com.ttcoachai.repository.CustomDrillRepository(database.customDrillDao())
            val v2Set = settingsManager.isDrillsSeededV2()
            val flagAlreadySet = v2Set || settingsManager.isDrillsSeeded()
            val existingCount = repo.count()
            fun encode(b: Map<String, ClosedRange<Double>>) = com.ttcoachai.util.PerPhaseTargetsCodec.encode(
                b.mapValues { (_, range) -> range.start.toFloat() to range.endInclusive.toFloat() }
            )
            val newJson = encode(com.ttcoachai.shared.drill.ShippedBaselines.protocolDefaultBands())
            // The set the v2..v5 migrations below were written for; they keep migrating towards it.
            val v6Bands = com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V6
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldSeed(flagAlreadySet, existingCount)) {
                val names = com.ttcoachai.util.SeededDrillsPolicy.SeedNames(
                    generalName = getString(R.string.exercise_forehand_general_name)
                )
                com.ttcoachai.util.SeededDrillsPolicy.seedMissing(
                    repo,
                    com.ttcoachai.util.SeededDrillsPolicy.buildSeedEntities(names, System.currentTimeMillis(), newJson)
                )
            }
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldReseed(v2Set)) {
                com.ttcoachai.util.SeededDrillsPolicy.retireAndriiSeed(repo)
                // Per-metric merge: only bands still equal to the old andrii default are replaced.
                fun pairs(b: Map<String, ClosedRange<Double>>) =
                    b.mapValues { (_, r) -> r.start.toFloat() to r.endInclusive.toFloat() }
                com.ttcoachai.util.SeededDrillsPolicy.reseedBands(
                    repo,
                    pairs(com.ttcoachai.shared.drill.ShippedBaselines.defaultBands()),
                    pairs(v6Bands)
                )
            }
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldReseedV3(settingsManager.isDrillsSeededV3())) {
                // v3: bands still equal to the v2 shipped default move to the re-derived ones; edits stay.
                fun pairsV3(b: Map<String, ClosedRange<Double>>) =
                    b.mapValues { (_, r) -> r.start.toFloat() to r.endInclusive.toFloat() }
                com.ttcoachai.util.SeededDrillsPolicy.reseedBands(
                    repo,
                    pairsV3(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V2),
                    pairsV3(v6Bands)
                )
            }
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldReseedV4(settingsManager.isDrillsSeededV4())) {
                // v4: ONLY knee_bend, and only if still the v3 default (130-160); edits stay.
                fun kneeOnly(b: Map<String, ClosedRange<Double>>) = b
                    .filterKeys { it == com.ttcoachai.shared.drill.DrillMetrics.METRIC_KNEE_BEND }
                    .mapValues { (_, r) -> r.start.toFloat() to r.endInclusive.toFloat() }
                com.ttcoachai.util.SeededDrillsPolicy.reseedBands(
                    repo,
                    kneeOnly(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V3),
                    kneeOnly(v6Bands)
                )
            }
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldReseedV5(settingsManager.isDrillsSeededV5())) {
                // v5 (key-frame metrics): bands still equal to the v5 peak-sampled default move to the key-frame set
                // (elbow_angle is absent from the new set -> removed); then the 2 brand-new lower-only keys are added
                // only if absent. User-edited / blanked bands stay.
                fun pairsV5(b: Map<String, ClosedRange<Double>>) =
                    b.mapValues { (_, r) -> r.start.toFloat() to r.endInclusive.toFloat() }
                val sb = com.ttcoachai.shared.drill.ShippedBaselines
                val dm = com.ttcoachai.shared.drill.DrillMetrics
                // Covers every custom_* row (clones, editor-made, community copies), not just the seed.
                com.ttcoachai.util.SeededDrillsPolicy.migrateKeyFrameV5(
                    repo,
                    pairsV5(v6Bands),
                    listOf(
                        pairsV5(sb.FOREHAND_PROTOCOL_BANDS_V5),
                        pairsV5(sb.FOREHAND_PROTOCOL_BANDS_V3),
                        pairsV5(sb.FOREHAND_PROTOCOL_BANDS_V2)
                    ),
                    deadKeys = setOf(dm.METRIC_ELBOW_ANGLE),
                    addedKeys = setOf(dm.METRIC_ELBOW_WINDUP, dm.METRIC_ELBOW_WORK)
                )
            }
            settingsManager.setDrillsSeeded(true)
            settingsManager.setDrillsSeededV2(true)
            settingsManager.setDrillsSeededV3(true)
            settingsManager.setDrillsSeededV4(true)
            settingsManager.setDrillsSeededV5(true)
            // After the band migrations above: the General row moves to whole-stroke leg/lean measurement.
            // Guarded by the row's own profile, so it needs no flag.
            fun floats(b: Map<String, ClosedRange<Double>>) =
                b.mapValues { (_, r) -> r.start.toFloat() to r.endInclusive.toFloat() }
            com.ttcoachai.util.SeededDrillsPolicy.upgradeGeneralToWholeStroke(
                repo,
                floats(com.ttcoachai.shared.drill.ShippedBaselines.protocolDefaultBands()),
                floats(v6Bands)
            )
            if (!settingsManager.isDrillsSeededV9()) {
                // v9: the topspin norm comes from lessons; only bands still equal to the v7 default move.
                com.ttcoachai.util.SeededDrillsPolicy.moveTopspinToLessonBands(
                    repo,
                    floats(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_PROTOCOL_BANDS_V7),
                    floats(com.ttcoachai.shared.drill.ShippedBaselines.protocolDefaultBands())
                )
                settingsManager.setDrillsSeededV9(true)
            }
            com.ttcoachai.util.SeededDrillsPolicy.retireRemovedSeeds(repo)
            com.ttcoachai.util.SeededDrillsPolicy.renameGeneralToTopspin(
                repo, getString(R.string.exercise_forehand_general_name)
            )
            // After all band migrations, so none of them touches it; existingCount was taken before any seeding.
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldSeedOnce(
                    settingsManager.isDrillsSeededV8(), tableWasEmpty = existingCount == 0
                )
            ) {
                com.ttcoachai.util.SeededDrillsPolicy.seedDrives(
                    repo,
                    getString(R.string.exercise_forehand_drive_low_arm_name),
                    getString(R.string.exercise_forehand_drive_high_arm_name),
                    System.currentTimeMillis(),
                    encode(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_DRIVE_LOW_ARM_BANDS),
                    encode(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_DRIVE_HIGH_ARM_BANDS)
                )
            }
            settingsManager.setDrillsSeededV8(true)
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldSeedOnce(
                    settingsManager.isDrillsSeededV10(), tableWasEmpty = existingCount == 0
                )
            ) {
                com.ttcoachai.util.SeededDrillsPolicy.seedTopspinBigSwing(
                    repo,
                    getString(R.string.exercise_forehand_topspin_big_swing_name),
                    System.currentTimeMillis(),
                    encode(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_TOPSPIN_BIG_SWING_BANDS)
                )
            }
            settingsManager.setDrillsSeededV10(true)
            if (!settingsManager.isDrillsSeededV12()) {
                // v12: narrow built-in bands (only bands still equal to an earlier default move) and the
                // short-swing topspin row.
                com.ttcoachai.util.SeededDrillsPolicy.moveBuiltInsToNarrowBands(repo)
            }
            if (com.ttcoachai.util.SeededDrillsPolicy.shouldSeedOnce(
                    settingsManager.isDrillsSeededV12(), tableWasEmpty = existingCount == 0
                )
            ) {
                com.ttcoachai.util.SeededDrillsPolicy.seedTopspinShortSwing(
                    repo,
                    getString(R.string.exercise_forehand_topspin_short_swing_name),
                    System.currentTimeMillis(),
                    encode(com.ttcoachai.shared.drill.ShippedBaselines.FOREHAND_TOPSPIN_SHORT_SWING_BANDS)
                )
            }
            settingsManager.setDrillsSeededV12(true)
        }

        // Initialize cloud sync (listens for auth state changes). sweepOrphans is gated on the
        // FIRST auth-state resolution rather than run unconditionally here: at onCreate() time
        // FirebaseAuth.currentUser can be transiently null for a user who IS signed in (auth
        // hasn't restored its cached session yet), and sweepOrphans deletes finalized orphan
        // files when it finds no signed-in user — running it before auth resolves would
        // permanently delete exactly the process-death orphans it exists to recover. The
        // auth-state listener's first callback reflects the resolved state (signed in or
        // genuinely signed out), so it is the correct trigger.
        val poseSweepStarted = java.util.concurrent.atomic.AtomicBoolean(false)
        cloudSyncManager.initialize(onAuthStateResolved = {
            if (poseSweepStarted.compareAndSet(false, true)) {
                Thread {
                    PoseUploadQueue.sweepOrphans(this)
                }.start()
            }
        })

        // Pose-upload cache eviction (component C's app-start sweep, see
        // docs/superpowers/specs/2026-07-23-pose-upload-firebase-design.md). Age/size-based,
        // does not depend on auth state, so it runs immediately. Touches disk (directory
        // listing, stat, delete) so it must not run on the main thread.
        Thread {
            PoseUploadQueue.evictOldCache(this)
        }.start()

        Log.i(TAG, "TT Coach Application started [SDK: ${android.os.Build.VERSION.SDK_INT}, DevMode: ${settingsManager.isDeveloperModeEnabled()}]")
    }
    
    override fun onTerminate() {
        super.onTerminate()
    }
    
    companion object {
        private const val TAG = "TTCoachApplication"
    }
}

