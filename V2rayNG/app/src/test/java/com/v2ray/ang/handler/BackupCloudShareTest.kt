package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * The share code and the checksum are the two pieces of the cloud share the phone has to get
 * exactly right: a digit the server never stored cannot resolve to a backup, and a checksum that
 * drifts turns a valid download into "no such code".
 */
class BackupCloudShareTest {

    @Test
    fun `six ascii digits are accepted as they are`() {
        assertEquals("123456", BackupCloudShare.normalizeCode("123456"))
    }

    @Test
    fun `surrounding whitespace is trimmed before the length check`() {
        assertEquals("000001", BackupCloudShare.normalizeCode("  000001\n"))
    }

    @Test
    fun `full width digits are rejected because the server stores ascii`() {
        assertNull(BackupCloudShare.normalizeCode("１２３４５６"))
    }

    @Test
    fun `arabic indic digits are rejected for the same reason`() {
        assertNull(BackupCloudShare.normalizeCode("١٢٣٤٥٦"))
    }

    @Test
    fun `wrong length is rejected`() {
        assertNull(BackupCloudShare.normalizeCode("12345"))
        assertNull(BackupCloudShare.normalizeCode("1234567"))
        assertNull(BackupCloudShare.normalizeCode(""))
    }

    @Test
    fun `letters and mixed content are rejected`() {
        assertNull(BackupCloudShare.normalizeCode("12345a"))
        assertNull(BackupCloudShare.normalizeCode("abc123"))
        assertNull(BackupCloudShare.normalizeCode("12 345"))
    }

    @Test
    fun `missing input is rejected without throwing`() {
        assertNull(BackupCloudShare.normalizeCode(null))
        assertNull(BackupCloudShare.normalizeCode("   "))
    }

    @Test
    fun `checksum is the lowercase hex sha256 of the file content`() {
        val file = Files.createTempFile("cloud-share", ".zip").toFile()
        try {
            file.writeText("v3ray")
            val expected = MessageDigest.getInstance("SHA-256")
                .digest("v3ray".toByteArray())
                .joinToString("") { "%02x".format(it) }
            val actual = BackupCloudShare.sha256(file)
            assertEquals(expected, actual)
            assertEquals(actual.lowercase(), actual)
            assertEquals(64, actual.length)
            assertEquals(true, actual.all { it in '0'..'9' || it in 'a'..'f' })
        } finally {
            file.delete()
        }
    }

    @Test
    fun `checksum differs for different content`() {
        val first = File.createTempFile("cloud-share-a", ".zip")
        val second = File.createTempFile("cloud-share-b", ".zip")
        try {
            first.writeText("a")
            second.writeText("b")
            assertNotEquals(BackupCloudShare.sha256(first), BackupCloudShare.sha256(second))
        } finally {
            first.delete()
            second.delete()
        }
    }

    private fun share(expiresAt: Long) = BackupCloudShare.Share(
        rowId = "row",
        code = "123456",
        fileId = "file",
        sha256 = "",
        size = 0L,
        createdAt = "",
        expiresAt = expiresAt,
    )

    @Test
    fun `a share without an expiry never expires`() {
        assertEquals(false, BackupCloudShare.isExpired(share(0L), now = Long.MAX_VALUE))
    }

    @Test
    fun `a share expires at its expiry instant`() {
        val now = 1_800_000_000_000L
        assertEquals(false, BackupCloudShare.isExpired(share(now + 1), now = now))
        assertEquals(true, BackupCloudShare.isExpired(share(now), now = now))
        assertEquals(true, BackupCloudShare.isExpired(share(now - 1), now = now))
    }

    @Test
    fun `the offered validity covers a day and a month`() {
        assertEquals(true, BackupCloudShare.TTL_DAYS.contains(1))
        assertEquals(true, BackupCloudShare.TTL_DAYS.contains(30))
        assertEquals(1, BackupCloudShare.TTL_DAYS.first())
    }

    @Test
    fun `a row with a null expiry still parses and never expires`() {
        // Appwrite answers null for columns added after the row was written (or left blank).
        val json = com.google.gson.JsonParser.parseString(
            """{"${'$'}id":"r1","code":"123456","fileId":"f1","sha256":null,"size":null,"expiresAt":null,"${'$'}createdAt":"2026-12-16T08:00:00.000+00:00"}"""
        ).asJsonObject
        val share = BackupCloudShare.parseShare(json)
        assertEquals("123456", share?.code)
        assertEquals(0L, share?.expiresAt)
        assertEquals(false, share?.let { BackupCloudShare.isExpired(it, now = Long.MAX_VALUE) })
    }

    @Test
    fun `a complete row keeps its expiry`() {
        val json = com.google.gson.JsonParser.parseString(
            """{"${'$'}id":"r2","code":"654321","fileId":"f2","sha256":"ab","size":42,"expiresAt":1800000000000,"${'$'}createdAt":"2026-12-16T08:00:00.000+00:00"}"""
        ).asJsonObject
        val share = BackupCloudShare.parseShare(json)
        assertEquals(1800000000000L, share?.expiresAt)
        assertEquals(42L, share?.size)
    }
}
