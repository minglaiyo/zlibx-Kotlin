package io.github.minglaiyo.zlibx.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupSnapshotTest {

    private val snapshot = BackupSnapshot(
        createdAt = 1_766_000_000_000L,
        appVersionName = "0.16.1",
        appVersionCode = 28,
        preferences = listOf(
            BackupPreference("theme_mode", BackupPreferenceType.STRING, "system"),
            BackupPreference("dynamic_color", BackupPreferenceType.BOOLEAN, "true"),
            BackupPreference("some_int", BackupPreferenceType.INT, "7"),
            BackupPreference("some_long", BackupPreferenceType.LONG, "1766000000000"),
            BackupPreference("some_float", BackupPreferenceType.FLOAT, "0.5"),
            BackupPreference("some_double", BackupPreferenceType.DOUBLE, "0.25"),
            BackupPreference(
                key = "string_set",
                type = BackupPreferenceType.STRING_SET,
                values = listOf("a", "b"),
            ),
            BackupPreference(
                "view_history",
                BackupPreferenceType.STRING,
                """[{"id":"1"},{"id":"2"}]""",
            ),
            BackupPreference(
                "favorite_books_u1",
                BackupPreferenceType.STRING,
                """["x","y","z"]""",
            ),
            BackupPreference(
                "server_download_history_u2",
                BackupPreferenceType.STRING,
                """[{"bookId":"b1"}]""",
            ),
        ),
        accounts = listOf(
            BackupAccount(
                userId = "u1",
                userKey = "key-1",
                email = "a@b.c",
                name = "reader",
                downloadsLeft = 5,
            ),
            BackupAccount(
                userId = "u2",
                userKey = "key-2",
                email = "d@e.f",
                name = "second",
            ),
        ),
        activeUserId = "u2",
    )

    @Test
    fun `json roundtrip keeps every field`() {
        val decoded = BackupSnapshot.parse(snapshot.toJson())

        assertEquals(snapshot, decoded)
    }

    @Test
    fun `active account follows activeUserId`() {
        assertEquals("u2", snapshot.activeAccount?.userId)

        val withoutActive = snapshot.copy(activeUserId = null)
        assertEquals("u1", withoutActive.activeAccount?.userId)
    }

    @Test
    fun `json roundtrip handles empty accounts`() {
        val decoded = BackupSnapshot.parse(snapshot.copy(accounts = emptyList(), activeUserId = null).toJson())

        assertEquals(0, decoded.accounts.size)
        assertNull(decoded.activeAccount)
    }

    @Test
    fun `summary counts modules and accounts`() {
        val summary = snapshot.summary()

        assertEquals(10, summary.preferenceCount)
        assertEquals(2, summary.historyCount)
        assertEquals(3, summary.favoriteCount)
        assertEquals(1, summary.downloadCount)
        assertEquals(2, summary.accountCount)
        assertEquals(listOf("a@b.c", "d@e.f"), summary.accountEmails)
    }

    @Test
    fun `summary tolerates corrupted array values`() {
        val broken = snapshot.copy(
            preferences = listOf(
                BackupPreference("view_history", BackupPreferenceType.STRING, "not json"),
                BackupPreference("favorite_books_u1", BackupPreferenceType.STRING, ""),
            ),
        )

        val summary = broken.summary()

        assertEquals(0, summary.historyCount)
        assertEquals(0, summary.favoriteCount)
    }

    @Test
    fun `v1 single account field is still readable`() {
        val v1 = """
            {
              "format": "zlibx-backup",
              "version": 1,
              "createdAt": 1766000000000,
              "appVersionName": "0.15.0",
              "appVersionCode": 27,
              "preferences": [],
              "account": {"userId": "old", "userKey": "old-key", "email": "old@x.y"}
            }
        """.trimIndent()

        val decoded = BackupSnapshot.parse(v1)

        assertEquals(1, decoded.accounts.size)
        assertEquals("old", decoded.accounts.single().userId)
        assertEquals("old", decoded.activeUserId)
    }

    @Test
    fun `foreign format is rejected`() {
        val json = snapshot.toJson().replace("\"zlibx-backup\"", "\"other\"")

        assertThrows(BackupArchiveException.UnsupportedFormat::class.java) {
            BackupSnapshot.parse(json)
        }
    }

    @Test
    fun `future version is rejected`() {
        val json = snapshot.toJson().replace("\"version\":2", "\"version\":3")

        assertThrows(BackupArchiveException.UnsupportedFormat::class.java) {
            BackupSnapshot.parse(json)
        }
    }

    @Test
    fun `unknown preference type is rejected`() {
        val json = snapshot.toJson().replace("\"type\":\"int\"", "\"type\":\"decimal\"")

        assertThrows(BackupArchiveException.UnsupportedFormat::class.java) {
            BackupSnapshot.parse(json)
        }
    }

    @Test
    fun `invalid json is rejected`() {
        assertThrows(BackupArchiveException.UnsupportedFormat::class.java) {
            BackupSnapshot.parse("{not json")
        }
    }
}
