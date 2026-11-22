package com.ttcoachai.pose

import com.ttcoachai.shared.io.PoseJsonV2Parser
import com.ttcoachai.shared.models.Keypoint2D
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.GZIPInputStream

class PoseSessionRecorderTest {

    private val MODEL = "mediapipe-pose-lite-gpu"

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun headerStampsTheModelNamePassedIn() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), "mediapipe-pose-full-cpu")
        recorder.start(videoWidth = 640, videoHeight = 480)
        recorder.onFrame(coco17Frame(), timestampMs = 0L)
        val finalFile = recorder.finish()
        requireNotNull(finalFile)
        assertEquals("mediapipe-pose-full-cpu", PoseJsonV2Parser.parse(gunzip(finalFile)).model)
    }

    @Test
    fun headerIntervalIsMedianSpacingNotMeanInflatedByDroppedFrames() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        // deltas 34,34,34,34,167,34,34,34 -> mean 50 ms, median 34 ms (what LiveDrillSession uses)
        var t = 1_000L
        recorder.onFrame(coco17Frame(), t)
        for (d in longArrayOf(34, 34, 34, 34, 167, 34, 34, 34)) { t += d; recorder.onFrame(coco17Frame(), t) }
        val seq = PoseJsonV2Parser.parse(gunzip(requireNotNull(recorder.finish())))
        assertEquals(34L, seq.intervalMs)
    }

    private fun coco17Frame(seed: Float = 0.5f): List<Keypoint2D> =
        (0 until 17).map { Keypoint2D(x = seed, y = seed, score = 0.9f) }

    private fun gunzip(file: File): String =
        GZIPInputStream(file.inputStream()).use { it.bufferedReader(Charsets.UTF_8).readText() }

    @Test
    fun framesWrittenThenFinishProducesValidFile() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        for (i in 0 until 5) {
            recorder.onFrame(coco17Frame(), timestampMs = i * 20L)
        }
        val finalFile = recorder.finish()
        requireNotNull(finalFile)
        assertTrue(finalFile.name.endsWith(".json.gz"))
        val seq = PoseJsonV2Parser.parse(gunzip(finalFile))
        assertEquals(5, seq.totalFrames)
        assertEquals(5, seq.frames.size)
        assertEquals(640, seq.videoWidth)
        assertEquals(480, seq.videoHeight)
    }

    @Test
    fun capStopsAcceptingFramesButFinishStillWorks() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        for (i in 0 until PoseSessionRecorder.MAX_FRAMES + 5) {
            recorder.onFrame(coco17Frame(), timestampMs = i * 20L)
        }
        val finalFile = recorder.finish()
        requireNotNull(finalFile)
        val seq = PoseJsonV2Parser.parse(gunzip(finalFile))
        assertEquals(PoseSessionRecorder.MAX_FRAMES, seq.totalFrames)
    }

    @Test
    fun abortDeletesTempFileAndLeavesNothingBehind() = runBlocking {
        val dir = tempFolder.newFolder()
        val recorder = PoseSessionRecorder(dir, MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        recorder.onFrame(coco17Frame(), timestampMs = 0L)
        recorder.abort()
        assertTrue(dir.listFiles()?.isEmpty() ?: true)
    }

    @Test
    fun onFrameAfterFinishDoesNotThrowAndDoesNotAlterOutput() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        for (i in 0 until 5) {
            recorder.onFrame(coco17Frame(), timestampMs = i * 20L)
        }
        val finalFile = recorder.finish()
        requireNotNull(finalFile)
        val before = gunzip(finalFile)

        recorder.onFrame(coco17Frame(), timestampMs = 999L)

        val after = gunzip(finalFile)
        assertEquals(before, after)
    }

    @Test
    fun onFrameAfterAbortDoesNotThrow() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        recorder.onFrame(coco17Frame(), timestampMs = 0L)
        recorder.abort()

        recorder.onFrame(coco17Frame(), timestampMs = 999L)
    }

    @Test
    fun secondFinishReturnsNull() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        recorder.onFrame(coco17Frame(), timestampMs = 0L)
        val first = recorder.finish()
        requireNotNull(first)

        val second = recorder.finish()
        assertEquals(null, second)
    }

    @Test
    fun finishReturnsNullWhenTempFileDeletedExternally() = runBlocking {
        // Simulates AppSettingsActivity's pose-upload-consent-revoked cache sweep racing with
        // an in-progress session: the temp file disappears out from under the recorder before
        // finish() runs. This must degrade to null, not throw.
        val dir = tempFolder.newFolder()
        val recorder = PoseSessionRecorder(dir, MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        recorder.onFrame(coco17Frame(), timestampMs = 0L)
        kotlinx.coroutines.delay(50) // let the single-thread writer actually create the temp file
        dir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }

        val result = recorder.finish()
        assertEquals(null, result)
    }

    @Test
    fun finishStillThrowsOnGenuineIoFailure() = runBlocking {
        // Distinguishes the null-degrade above from a real write failure, which must still
        // surface rather than silently swallow.
        val dir = tempFolder.newFolder()
        val recorder = PoseSessionRecorder(dir, MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        recorder.onFrame(coco17Frame(), timestampMs = 0L)
        kotlinx.coroutines.delay(50)
        dir.setWritable(false)
        try {
            var threw = false
            try {
                recorder.finish()
            } catch (e: Exception) {
                threw = true
            }
            assertTrue(threw)
        } finally {
            dir.setWritable(true) // let TemporaryFolder clean up afterwards
        }
    }

    @Test
    fun finishAfterAbortShortCircuitsRatherThanThrowing() = runBlocking {
        val recorder = PoseSessionRecorder(tempFolder.newFolder(), MODEL)
        recorder.start(videoWidth = 640, videoHeight = 480)
        recorder.onFrame(coco17Frame(), timestampMs = 0L)
        recorder.abort()

        val result = recorder.finish()
        assertEquals(null, result)
    }
}
