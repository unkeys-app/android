package com.unkeys

import com.unkeys.data.ModelManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModelIntegrityTest {
    @Test
    fun verifiesValidAndRejectsInvalidSha256() {
        val tmp = File.createTempFile("unkeys-sha-test", ".bin")
        try {
            tmp.writeText("hello unkeys", Charsets.UTF_8)
            val expected = ModelManager.computeFileSha256(tmp)
            assertEquals(64, expected.length)
            assertTrue(ModelManager.verifyFileSha256(tmp, expected))
            assertTrue(ModelManager.verifyFileSha256(tmp, expected.uppercase()))
            assertFalse(ModelManager.verifyFileSha256(tmp, "0".repeat(64)))
            assertFalse(ModelManager.verifyFileSha256(tmp, "short"))
        } finally {
            tmp.delete()
        }
    }
}
