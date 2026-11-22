package com.ttcoachai.shared.models

enum class CorrectionType {
    WRIST,
    BODY_ROTATION,
    FOLLOW_THROUGH,
    CONTACT_HEIGHT,
    ELBOW_POSITION,
    ELBOW_BEND,       // elbow WORK: how much the elbow closes wind-up -> finish (elbow_work), RTM-only
    ELBOW_WINDUP,     // elbow angle at wind-up (elbow_windup), RTM-only
    STROKE_SPEED,
    KNEE_BEND,
    POSTURE,          // torso lean / spine vs vertical, RTM-only
    GENERAL
}
