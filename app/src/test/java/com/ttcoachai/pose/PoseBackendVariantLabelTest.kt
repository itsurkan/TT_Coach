package com.ttcoachai.pose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseBackendVariantLabelTest {

    @Test
    fun liteGpuLabelIsStable() {
        assertEquals("mediapipe-pose-lite-gpu", PoseBackendVariant.MEDIAPIPE_LITE_GPU.modelLabel())
    }

    @Test
    fun allVariantsMapToUniqueLabels() {
        val labels = PoseBackendVariant.values().map { it.modelLabel() }
        assertEquals(PoseBackendVariant.values().size, labels.toSet().size)
        assertTrue(labels.all { it.startsWith("mediapipe-pose-") && it == it.lowercase() && !it.contains('_') })
    }
}
