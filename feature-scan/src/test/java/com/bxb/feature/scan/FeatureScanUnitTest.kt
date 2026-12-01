package com.bxb.feature.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class FeatureScanUnitTest {
    @Test
    fun `ScanEnhancementFilter and ScannerMode enums expose expected entries`() {
        assertEquals(4, ScanEnhancementFilter.entries.size)
        assertEquals(4, ScannerMode.entries.size)
        assertEquals(3, ExportEncodingFormat.entries.size)
    }
}
