package io.github.minglaiyo.zlibx.feature.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 版本比较测试（对照原版 update_provider 的发布号比较）。 */
class UpdateCheckerTest {

    @Test
    fun `normalize strips v prefix`() {
        assertEquals("0.16.1", UpdateChecker.normalize("v0.16.1"))
        assertEquals("0.16.1", UpdateChecker.normalize("V0.16.1"))
        assertEquals("0.16.1", UpdateChecker.normalize("0.16.1"))
    }

    @Test
    fun `semantic compare`() {
        assertTrue(UpdateChecker.isNewer("0.16.2", "0.16.1"))
        assertTrue(UpdateChecker.isNewer("0.17.0", "0.16.9"))
        assertTrue(UpdateChecker.isNewer("1.0", "0.99.99"))
        assertFalse(UpdateChecker.isNewer("0.16.1", "0.16.1"))
        assertFalse(UpdateChecker.isNewer("0.16.0", "0.16.1"))
        assertFalse(UpdateChecker.isNewer("0.15", "0.16.1"))
    }
}
