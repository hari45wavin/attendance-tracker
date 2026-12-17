package com.hariom.attendancetracker.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetablePreprocessorPolicyTest {

    @Test
    fun shouldPreserveOriginalImage_withinThresholds_returnsTrue() {
        assertTrue(
            TimetablePreprocessorPolicy.shouldPreserveOriginalImage(
                sizeBytes = TimetablePreprocessorPolicy.MAX_ORIGINAL_BYTES,
                width = 1080,
                height = 2048,
                requiresExifTransform = false
            )
        )
        assertTrue(
            TimetablePreprocessorPolicy.shouldPreserveOriginalImage(
                sizeBytes = 500_000,
                width = 2048,
                height = 1536,
                requiresExifTransform = false
            )
        )
    }

    @Test
    fun shouldPreserveOriginalImage_exceedingSizeOrDimensionOrExif_returnsFalse() {
        // Size > 2.5 MB
        assertFalse(
            TimetablePreprocessorPolicy.shouldPreserveOriginalImage(
                sizeBytes = TimetablePreprocessorPolicy.MAX_ORIGINAL_BYTES + 1,
                width = 1080,
                height = 1920,
                requiresExifTransform = false
            )
        )
        // Longest side > 2048 px
        assertFalse(
            TimetablePreprocessorPolicy.shouldPreserveOriginalImage(
                sizeBytes = 400_000,
                width = 2049,
                height = 1080,
                requiresExifTransform = false
            )
        )
        // EXIF transform needed
        assertFalse(
            TimetablePreprocessorPolicy.shouldPreserveOriginalImage(
                sizeBytes = 400_000,
                width = 1080,
                height = 1920,
                requiresExifTransform = true
            )
        )
    }

    @Test
    fun computeScaledDimensions_scalesLongestSideTo2048Proportionally() {
        val (w1, h1) = TimetablePreprocessorPolicy.computeScaledDimensions(4096, 2048)
        assertEquals(2048, w1)
        assertEquals(1024, h1)

        val (w2, h2) = TimetablePreprocessorPolicy.computeScaledDimensions(3000, 4000)
        assertEquals(1536, w2)
        assertEquals(2048, h2)

        val (w3, h3) = TimetablePreprocessorPolicy.computeScaledDimensions(1200, 1600)
        assertEquals(1200, w3)
        assertEquals(1600, h3)
    }

    @Test
    fun computePdfRenderDimensions_targets2048WidthProportionally() {
        val (w, h) = TimetablePreprocessorPolicy.computePdfRenderDimensions(
            pageWidthPts = 595,
            pageHeightPts = 842
        )
        assertEquals(2048, w)
        assertTrue(h > 2800)
    }
}
