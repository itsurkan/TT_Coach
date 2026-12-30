package com.ttcoachai.models

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "custom_drills")
data class CustomDrillEntity(
    @PrimaryKey val drillType: String,
    val name: String,
    val baseTemplate: String,
    val createdAtMs: Long,
    val focusCsv: String = "",
    val referenceType: String = "standard",
    val baselineId: Long? = null,
    val strictnessX: Float = 1.0f,
    val perPhaseTargetsJson: String = "",
    val sharedCommunityId: String? = null,
    /** `MovementProfile` key (shared): "general" (widened locomotion tolerance) or "whole_stroke"
     *  (whole-stroke stance sampling; must travel with its bands), null for the default. Set only by
     *  seeding; the editor does not expose it but keeps it on edit/clone. Deliberately excluded
     *  from CommunityDrillMapper (never syncs to Firestore), same precedent as drillType/baselineId. */
    val movementProfile: String? = null
)
