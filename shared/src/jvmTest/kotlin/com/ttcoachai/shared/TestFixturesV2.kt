package com.ttcoachai.shared

import com.ttcoachai.shared.io.PoseJsonV2Parser
import com.ttcoachai.shared.models.PoseSequence2D

/** Loads schema-v2 RTMPose fixtures from commonTest resources (JVM classpath). */
object TestFixturesV2 {

    fun loadAndriiRtm(): PoseSequence2D = parse("fixtures/andrii_1_rtm.json")

    fun loadVideo2Rtm(): PoseSequence2D = parse("fixtures/video_2_rtm.json")

    fun loadVideo3Rtm(): PoseSequence2D = parse("fixtures/video_3_rtm.json")

    fun loadVideo4Rtm(): PoseSequence2D = parse("fixtures/video_4_rtm.json")

    fun loadAndriiVision(): PoseSequence2D = parse("fixtures/andrii_1_vision.json")

    fun loadVideo2Vision(): PoseSequence2D = parse("fixtures/video_2_vision.json")

    /** iOS RTMPose backend exports (RTMPoseExport CLI — same ONNX pipeline as the app). */
    fun loadAndriiIosRtm(): PoseSequence2D = parse("fixtures/andrii_1_ios_rtm.json")

    fun loadVideo2IosRtm(): PoseSequence2D = parse("fixtures/video_2_ios_rtm.json")

    /** 2026-11-22 device smoke-test streams (MediaPipe-lite, schema v2); run2 turns ~45deg mid-stream. */
    fun smokeRun1SideMp(): PoseSequence2D = parse("fixtures/smoke_run1_side_mp.json")

    fun smokeRun2Side45Mp(): PoseSequence2D = parse("fixtures/smoke_run2_side45_mp.json")

    /** 2026-11-22b device sessions (MediaPipe-lite, schema v2; header intervalMs is the MEAN spacing: 44/47 ms). */
    fun smokeBS1Mp(): PoseSequence2D = parse("fixtures/smokeB_s1_mp.json")

    fun smokeBS2Mp(): PoseSequence2D = parse("fixtures/smokeB_s2_mp.json")

    private fun parse(path: String): PoseSequence2D = PoseJsonV2Parser.parse(loadResource(path))

    private fun loadResource(path: String): String {
        val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream(path)
            ?: ClassLoader.getSystemResourceAsStream(path)
            ?: throw IllegalStateException("Test resource not found on classpath: $path")
        return stream.bufferedReader(Charsets.UTF_8).readText()
    }
}
