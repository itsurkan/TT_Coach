package com.ttcoachai.shared.analysis

import com.ttcoachai.shared.models.Coco17
import com.ttcoachai.shared.models.Keypoint2D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Writes a synthetic nose and ears into [kp] so that [CameraViewEstimator] reads [angleDeg]
 * (0 = side, + = in front, - = behind). Torso length of the skeleton must be [torso].
 * [facing] = +1 looks towards +x, -1 is the mirrored player.
 */
fun putHead(kp: MutableList<Keypoint2D>, angleDeg: Float, torso: Float = 0.25f, facing: Float = 1f, score: Float = 1f) {
    val raw = (angleDeg + CameraViewEstimator.ZERO_OFFSET_DEG) * PI.toFloat() / 180f
    val earMidX = 0.52f
    val earSep = sin(raw) * 0.155f * torso
    kp[Coco17.LEFT_EAR] = Keypoint2D(earMidX + earSep / 2f, 0.20f, score)
    kp[Coco17.RIGHT_EAR] = Keypoint2D(earMidX - earSep / 2f, 0.20f, score)
    kp[Coco17.NOSE] = Keypoint2D(earMidX + facing * cos(raw) * 0.115f * torso, 0.20f, score)
}

/** Writes shoulders into [kp] so that the signed shoulder reading is [chestDeg] (+ = chest to the camera). */
fun putShoulders(kp: MutableList<Keypoint2D>, chestDeg: Float, torso: Float = 0.25f) {
    val sep = sin(chestDeg * PI.toFloat() / 180f) * CameraViewEstimator.SHOULDERS_TO_TORSO_RATIO * torso
    kp[Coco17.LEFT_SHOULDER] = Keypoint2D(0.5f + sep / 2f, 0.30f, 1f)
    kp[Coco17.RIGHT_SHOULDER] = Keypoint2D(0.5f - sep / 2f, 0.30f, 1f)
}

/**
 * A standing skeleton (torso 0.25, aspect 1) whose head reads [angleDeg] and whose shoulders read
 * [chestDeg]; by default both say the same.
 */
fun headSkeleton(angleDeg: Float, facing: Float = 1f, chestDeg: Float = angleDeg): List<Keypoint2D> {
    val kp = MutableList(17) { Keypoint2D(0.5f, 0.5f, 1f) }
    putShoulders(kp, chestDeg)
    kp[Coco17.LEFT_HIP] = Keypoint2D(0.49f, 0.55f, 1f)
    kp[Coco17.RIGHT_HIP] = Keypoint2D(0.51f, 0.55f, 1f)
    putHead(kp, angleDeg, facing = facing)
    return kp
}
