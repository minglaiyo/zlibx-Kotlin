package io.github.minglaiyo.zlibx.feature.backup.data

import io.github.minglaiyo.zlibx.core.auth.SessionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountBackupRulesTest {

    private fun account(id: String) = SessionSnapshot(
        userId = id,
        userKey = "key-$id",
        email = "$id@example.com",
    )

    @Test
    fun `current account is first and not duplicated`() {
        val merged = AccountBackupRules.mergeForExport(
            saved = listOf(account("u1"), account("u2")),
            current = account("u2"),
        )

        assertEquals(listOf("u2", "u1"), merged.map { it.userId })
    }

    @Test
    fun `current account is prepended when missing from saved list`() {
        val merged = AccountBackupRules.mergeForExport(
            saved = listOf(account("u1")),
            current = account("u3"),
        )

        assertEquals(listOf("u3", "u1"), merged.map { it.userId })
    }

    @Test
    fun `duplicates and invalid entries are dropped`() {
        val merged = AccountBackupRules.mergeForExport(
            saved = listOf(
                account("u1"),
                account("u1"),
                SessionSnapshot(userId = "", userKey = ""),
                SessionSnapshot(userId = "u9", userKey = ""),
            ),
            current = null,
        )

        assertEquals(listOf("u1"), merged.map { it.userId })
    }

    @Test
    fun `empty input yields empty list`() {
        assertEquals(emptyList<SessionSnapshot>(), AccountBackupRules.mergeForExport(emptyList(), null))
    }
}
