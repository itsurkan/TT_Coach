package com.ttcoachai.managers

import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.ttcoachai.LocaleHelper
import com.ttcoachai.R
import com.ttcoachai.TrainingActivity
import com.ttcoachai.adapters.FeedbackListAdapter
import com.ttcoachai.databinding.ActivityTrainingBinding
import com.ttcoachai.pose.ViewGuide
import com.ttcoachai.shared.drill.FeedbackLang
import com.ttcoachai.shared.drill.ViewStatus
import com.ttcoachai.shared.feedback.LiveFeedbackCatalog
import com.ttcoachai.shared.models.CorrectionType
import com.ttcoachai.shared.models.CorrectionTypeAvailability
import com.ttcoachai.shared.models.FeedbackItem
import com.ttcoachai.ui.dialogs.FeedbackExplanationSheet

/**
 * Manages UI interactions and updates for TrainingActivity
 */
class TrainingUIController(
    private val activity: TrainingActivity,
    private val binding: ActivityTrainingBinding,
    private val settingsManager: SettingsManager,
    private val stateManager: TrainingStateManager,
    private val onToggleTraining: () -> Unit,
    private val onEndSession: () -> Unit
) {
    private val feedbackAdapter = FeedbackListAdapter(onRowClick = ::showFeedbackExplanation)

    /** All 9 correction-toggle chips (drill-menu bottom sheet), paired with their [CorrectionType].
     *  Visibility per live path is driven by [setCorrectionChipsForPath]; the stored per-type
     *  enabled setting is never touched by hiding a chip. */
    private val correctionChipPairs by lazy {
        listOf(
            binding.drillMenu.chipWrist to CorrectionType.WRIST,
            binding.drillMenu.chipRotation to CorrectionType.BODY_ROTATION,
            binding.drillMenu.chipFollowThrough to CorrectionType.FOLLOW_THROUGH,
            binding.drillMenu.chipContactHeight to CorrectionType.CONTACT_HEIGHT,
            binding.drillMenu.chipElbow to CorrectionType.ELBOW_POSITION,
            binding.drillMenu.chipKneeBend to CorrectionType.KNEE_BEND,
            binding.drillMenu.chipElbowBend to CorrectionType.ELBOW_BEND,
            binding.drillMenu.chipElbowWindup to CorrectionType.ELBOW_WINDUP,
            binding.drillMenu.chipPosture to CorrectionType.POSTURE,
            binding.drillMenu.chipSpeed to CorrectionType.STROKE_SPEED,
        )
    }

    /**
     * Camera-placement prompt card over the live preview, shown until the start gate opens.
     * Both pause/resume controls do nothing before the gate opens, so the round button (which
     * would show through the semi-transparent card) is hidden and the bottom-sheet one is disabled.
     */
    fun setPlacementPromptVisible(visible: Boolean) {
        binding.placementPromptPanel.visibility = if (visible) View.VISIBLE else View.GONE
        binding.root.findViewById<View>(R.id.fab_pause_play)?.visibility = if (visible) View.GONE else View.VISIBLE
        val resume = binding.drillMenu.btnPauseResume
        resume.isEnabled = !visible
        // TTC.Button.Ghost has a fixed text colour, so isEnabled alone would not change its look.
        resume.alpha = if (visible) 0.4f else 1f
    }

    /** Found camera side inside the prompt card; hidden while nothing is known. */
    fun setPlacementView(status: ViewStatus, noCues: Boolean) {
        val textRes = if (noCues) noCuesTextRes(status) else when (status) {
            ViewStatus.SIDE -> R.string.placement_view_side
            ViewStatus.FRONT_45 -> R.string.placement_view_front45
            ViewStatus.FRONT -> R.string.placement_view_front
            else -> null
        }
        textRes?.let { binding.placementPromptView.setText(it) }
        binding.placementPromptView.visibility = if (textRes != null) View.VISIBLE else View.GONE
    }

    /** Compact mid-session banner; null hides it. */
    internal fun setPlacementBanner(banner: ViewGuide.Banner?) {
        binding.placementBanner.text = when (banner) {
            null -> null
            is ViewGuide.Banner.NoCues -> activity.getString(noCuesTextRes(banner.status))
            is ViewGuide.Banner.Learning ->
                activity.getString(R.string.placement_learning, banner.collected, banner.needed)
            ViewGuide.Banner.LegsNotSeen -> activity.getString(R.string.placement_legs_not_seen)
        }
        binding.placementBanner.visibility = if (banner != null) View.VISIBLE else View.GONE
    }

    private fun noCuesTextRes(status: ViewStatus): Int = when (status) {
        ViewStatus.BEHIND -> R.string.placement_view_behind
        else -> R.string.placement_view_no_drill_cues
    }

    fun setOnPlacementStartAnyway(onClick: () -> Unit) {
        binding.btnPlacementStartAnyway.setOnClickListener { onClick() }
    }

    /** Toggles chip VISIBILITY only for the given live path — never mutates the stored
     *  `settingsManager.isCorrectionTypeEnabled` state for a hidden chip's type. */
    fun setCorrectionChipsForPath(livePath: Boolean) {
        val visible = CorrectionTypeAvailability.visibleFor(livePath)
        correctionChipPairs.forEach { (chip, type) ->
            chip.visibility = if (type in visible) View.VISIBLE else View.GONE
        }
    }

    fun setup() {
        setupBottomSheet()
        setupButtons()
        setupRecyclerView()
        setupFeedbackSettings()
        setupFeedbackSettingsCollapse()
        updateStats() // render formatted 0/0 · 0% at start, before the first stroke fires
    }

    private fun setupBottomSheet() {
        val bottomSheetBehavior = BottomSheetBehavior.from(binding.bottomSheet)
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED
        bottomSheetBehavior.isHideable = false
        bottomSheetBehavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                if (newState == BottomSheetBehavior.STATE_EXPANDED) refreshRepCarousel()
            }
            override fun onSlide(bottomSheet: View, slideOffset: Float) {}
        })
    }

    private fun setupButtons() {
        binding.drillMenu.btnPauseResume.setOnClickListener { onToggleTraining() }
        binding.drillMenu.btnEndSession.setOnClickListener { onEndSession() }
        binding.drillMenu.cardFullReport.setOnClickListener { onEndSession() }
        binding.root.findViewById<View>(R.id.fab_pause_play)?.setOnClickListener { onToggleTraining() }
    }

    private fun setupRecyclerView() {
        binding.drillMenu.rvFeedbackList.apply {
            layoutManager = LinearLayoutManager(activity)
            adapter = feedbackAdapter
        }
    }

    private fun setupFeedbackSettings() {
        // Cues per session (3/5/10)
        val cuesButtons = listOf(
            binding.drillMenu.btnCues3,
            binding.drillMenu.btnCues5,
            binding.drillMenu.btnCues10,
            binding.drillMenu.btnCuesAnnoying
        )
        fun selectCues(count: Int, persist: Boolean) {
            val selected = when (count) {
                5 -> binding.drillMenu.btnCues5
                10 -> binding.drillMenu.btnCues10
                SettingsManager.FEEDBACK_FREQUENCY_EVERY_STROKE -> binding.drillMenu.btnCuesAnnoying
                else -> binding.drillMenu.btnCues3
            }
            cuesButtons.forEach { styleSegment(it, it === selected) }
            if (persist) settingsManager.setFeedbackFrequency(count)
        }
        binding.drillMenu.btnCues3.setOnClickListener { selectCues(3, persist = true) }
        binding.drillMenu.btnCues5.setOnClickListener { selectCues(5, persist = true) }
        binding.drillMenu.btnCues10.setOnClickListener { selectCues(10, persist = true) }
        binding.drillMenu.btnCuesAnnoying.setOnClickListener {
            selectCues(SettingsManager.FEEDBACK_FREQUENCY_EVERY_STROKE, persist = true)
        }
        selectCues(settingsManager.getFeedbackFrequency(), persist = false)

        // Corrections
        correctionChipPairs.forEach { (chip, type) ->
            chip.isChecked = settingsManager.isCorrectionTypeEnabled(type)
            chip.setOnCheckedChangeListener { _, isChecked ->
                settingsManager.setCorrectionTypeEnabled(type, isChecked)
            }
        }
        // Default to the RTM path so the correct 7-chip set is shown before
        // decideCameraModeAndStart resolves the actual path (async baseline lookup).
        setCorrectionChipsForPath(true)
    }

    private fun setupFeedbackSettingsCollapse() {
        val content = binding.drillMenu.groupFeedbackSettingsContent
        val chevron = binding.drillMenu.ivFeedbackSettingsChevron
        content.visibility = View.GONE // collapsed by default each time the screen opens
        chevron.rotation = 0f

        binding.drillMenu.headerFeedbackSettings.setOnClickListener {
            val expanding = content.visibility != View.VISIBLE
            content.visibility = if (expanding) View.VISIBLE else View.GONE
            chevron.animate().rotation(if (expanding) 180f else 0f).setDuration(150).start()
        }
    }

    private fun styleSegment(btn: MaterialButton, active: Boolean) {
        val ctx = activity
        val bgColor = if (active) R.color.ttc_gold_container else android.R.color.transparent
        val textColor = if (active) R.color.ttc_gold_accent else R.color.ttc_text_2
        val font = if (active) R.font.inter_tight_bold else R.font.inter_tight_semibold
        btn.backgroundTintList = ContextCompat.getColorStateList(ctx, bgColor)
        btn.setTextColor(ContextCompat.getColor(ctx, textColor))
        btn.strokeColor = ContextCompat.getColorStateList(ctx, R.color.ttc_gold_container_outline)
        btn.strokeWidth = if (active) ctx.resources.displayMetrics.density.toInt().coerceAtLeast(1) else 0
        btn.typeface = ResourcesCompat.getFont(ctx, font)
    }

    fun updateUIForTrainingState(isActive: Boolean) {
        val icon = if (isActive) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val text = activity.getString(if (isActive) R.string.btn_pause else R.string.btn_resume)
        
        binding.root.findViewById<com.google.android.material.floatingactionbutton.FloatingActionButton>(R.id.fab_pause_play)?.setImageResource(icon)
        binding.drillMenu.btnPauseResume.text = text
        binding.drillMenu.btnPauseResume.setIconResource(icon)
        if (!isActive) refreshRepCarousel()
    }

    /**
     * Refreshes the paused-panel stroke-snapshot carousel ([R.id.rep_carousel_live]) from
     * [TrainingStateManager.getRepPoses] — the last-up-to-10 reps, clean or flagged, recorded on
     * the RTM live path. Highlight is the most-flagged [CorrectionType] from
     * [TrainingStateManager.getFeedbackCounts] (already sorted descending; null when nothing has
     * been flagged this session yet, matching [com.ttcoachai.views.RepCarouselView]'s own
     * null-highlight fallback).
     *
     * Called only on pause ([updateUIForTrainingState]) and on bottom-sheet expand
     * ([setupBottomSheet]) — never per-frame/per-rep, since [com.ttcoachai.views.RepCarouselView]
     * renders skeletons, which is expensive to redo while the panel is usually collapsed during
     * play. The wrapping card is hidden whenever the carousel has nothing usable to show (e.g.
     * right at session start, before any rep has been captured) — same graceful-degradation rule
     * `SessionReviewFragment` uses for its own stroke-snapshot card.
     */
    private fun refreshRepCarousel() {
        val highlight = stateManager.getFeedbackCounts().firstOrNull()?.first
        binding.drillMenu.repCarouselLive.setReps(stateManager.getRepPoses(), highlight)
        binding.drillMenu.cardStrokeSnapshotLive.visibility = binding.drillMenu.repCarouselLive.visibility
    }

    fun updateStats() {
        val totalHits = stateManager.getTotalHits()
        val accuracy = if (totalHits > 0) (stateManager.getSuccessfulHits().toFloat() / totalHits * 100).toInt() else 0

        binding.root.findViewById<android.widget.TextView>(R.id.tv_hits_count)?.text = totalHits.toString()
        binding.root.findViewById<android.widget.TextView>(R.id.tv_accuracy_percent)?.text = activity.getString(R.string.format_percent_simple, accuracy)
        
        binding.drillMenu.tvTotalHits.text = totalHits.toString()
        binding.drillMenu.tvAccuracy.text = activity.getString(R.string.format_percent_simple, accuracy)
        
        val successfulHits = stateManager.getSuccessfulHits()
        val targetHits = 20
        binding.drillMenu.progressDrill.progress = (successfulHits.toFloat() / targetHits * 100).toInt()
        binding.drillMenu.tvDrillProgress.text = activity.getString(R.string.hits_progress_format, successfulHits, targetHits)
        
        feedbackAdapter.updateFeedback(stateManager.getFeedbackCounts())
        val excluded = stateManager.getExcludedReps()
        binding.drillMenu.tvFlagged.text = activity.getString(R.string.live_flagged_count, stateManager.getFlaggedTotal()) +
            if (excluded > 0) " · " + activity.getString(R.string.live_excluded_count, excluded) else ""
    }

    private fun currentLang(): FeedbackLang =
        if (LocaleHelper.getSavedLanguage(activity) == "uk") FeedbackLang.UA else FeedbackLang.EN

    private fun showFeedbackExplanation(type: CorrectionType, count: Int) {
        val lang = currentLang()
        val recentMessages = stateManager.getRecentMessagesFor(type).map { message ->
            LiveFeedbackCatalog.resolve(message, short = false, lang = lang) ?: message
        }
        val sheet = FeedbackExplanationSheet.newInstance(
            type = type,
            flaggedCount = count,
            lang = lang,
            recentMessages = recentMessages
        )
        sheet.show(activity.supportFragmentManager, FeedbackExplanationSheet.TAG)
    }

}
