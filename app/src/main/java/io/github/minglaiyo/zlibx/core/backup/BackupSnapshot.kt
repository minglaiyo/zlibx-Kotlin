package io.github.minglaiyo.zlibx.core.backup

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** 备份里单个偏好项的存储类型；与 DataStore 的 Preferences 值类型一一对应。 */
enum class BackupPreferenceType(val wireName: String) {
    STRING("string"),
    BOOLEAN("boolean"),
    INT("int"),
    LONG("long"),
    FLOAT("float"),
    DOUBLE("double"),
    STRING_SET("string_set"),
    ;

    companion object {
        fun fromWire(raw: String?): BackupPreferenceType? = entries.firstOrNull { it.wireName == raw }
    }
}

/**
 * 一条偏好项。标量放在 [value]，字符串集合放在 [values]。
 *
 * 为什么带类型标记：JSON 只有 number 一种数字，Int/Long/Float/Double
 * 回写 DataStore 需要原类型（键类型由 API 决定），只靠字面量无法
 * 可靠还原。
 */
data class BackupPreference(
    val key: String,
    val type: BackupPreferenceType,
    val value: String? = null,
    val values: List<String>? = null,
)

/** 备份中的账号凭据（对应 `remix_userid` / `remix_userkey` 等）。 */
data class BackupAccount(
    val userId: String,
    val userKey: String,
    val email: String = "",
    val name: String = "",
    val downloadsLeft: Int? = null,
)

/** 备份内容的统计摘要，用于导入前的确认对话框。 */
data class BackupSummary(
    val preferenceCount: Int,
    val historyCount: Int,
    val favoriteCount: Int,
    val downloadCount: Int,
    val accountCount: Int,
    val accountEmails: List<String>,
)

/**
 * 一次备份的完整快照（不含加密容器）。
 *
 * 设计：偏好项**整体导出**而不是逐模块挑字段——新增设置项自动进入
 * 备份，不会出现「加了功能忘了改备份」的漏项；按账号隔离的键
 * （`favorite_books_<uid>`、`server_download_history_<uid>`）也天然
 * 覆盖多账号数据。恢复采用合并写：同键覆盖，未备份的键保留。
 *
 * 账号部分从 v2 起是列表 + `activeUserId`：多账号分支备份全部账号，
 * 单账号分支只写一个元素。读取端兼容 v1 的单个 `account` 字段。
 */
data class BackupSnapshot(
    val createdAt: Long,
    val appVersionName: String,
    val appVersionCode: Int,
    val preferences: List<BackupPreference>,
    val accounts: List<BackupAccount> = emptyList(),
    val activeUserId: String? = null,
) {

    /** 备份里的「当前登录账号」：按 [activeUserId] 找，找不到就取第一个。 */
    val activeAccount: BackupAccount?
        get() = activeUserId?.let { id -> accounts.firstOrNull { it.userId == id } }
            ?: accounts.firstOrNull()

    /** 统计各模块条数；无法解析的 JSON 数组按 0 计（备份本身可能来自更早版本）。 */
    fun summary(): BackupSummary = BackupSummary(
        preferenceCount = preferences.size,
        historyCount = arrayLength(stringValue(PREF_VIEW_HISTORY)),
        favoriteCount = preferences
            .filter { it.key.startsWith(FAVORITE_KEY_PREFIX) }
            .sumOf { arrayLength(it.value) },
        downloadCount = preferences
            .filter { it.key.startsWith(DOWNLOAD_HISTORY_KEY_PREFIX) }
            .sumOf { arrayLength(it.value) },
        accountCount = accounts.size,
        accountEmails = accounts.mapNotNull { it.email.takeIf(String::isNotBlank) }.distinct(),
    )

    /** 序列化为明文 JSON（随后由 [BackupCrypto] 加密）。 */
    fun toJson(): String {
        val preferencesJson = JSONArray()
        for (preference in preferences) {
            val obj = JSONObject()
            obj.put(FIELD_KEY, preference.key)
            obj.put(FIELD_TYPE, preference.type.wireName)
            when (preference.type) {
                BackupPreferenceType.STRING_SET -> obj.put(
                    FIELD_VALUES,
                    JSONArray(preference.values.orEmpty()),
                )
                else -> obj.put(FIELD_VALUE, preference.value.orEmpty())
            }
            preferencesJson.put(obj)
        }

        val accountsJson = JSONArray()
        for (account in accounts) {
            accountsJson.put(
                JSONObject()
                    .put(FIELD_USER_ID, account.userId)
                    .put(FIELD_USER_KEY, account.userKey)
                    .put(FIELD_EMAIL, account.email)
                    .put(FIELD_NAME, account.name)
                    .apply { account.downloadsLeft?.let { put(FIELD_DOWNLOADS_LEFT, it) } },
            )
        }

        val root = JSONObject()
        root.put(FIELD_FORMAT, FORMAT)
        root.put(FIELD_VERSION, BackupSnapshot.VERSION)
        root.put(FIELD_CREATED_AT, createdAt)
        root.put(FIELD_APP_VERSION_NAME, appVersionName)
        root.put(FIELD_APP_VERSION_CODE, appVersionCode)
        root.put(FIELD_PREFERENCES, preferencesJson)
        root.put(FIELD_ACCOUNTS, accountsJson)
        activeUserId?.let { root.put(FIELD_ACTIVE_USER_ID, it) }
        return root.toString()
    }

    private fun stringValue(key: String): String? =
        preferences.firstOrNull { it.key == key && it.type == BackupPreferenceType.STRING }?.value

    private fun arrayLength(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        return runCatching { JSONArray(raw).length() }.getOrDefault(0)
    }

    companion object {

        /** 文件内容的格式标识。 */
        const val FORMAT: String = "zlibx-backup"

        /**
         * 快照结构版本。字段只增不改；不兼容的变更必须递增。
         * v2：`account` 单对象 → `accounts` 列表 + `activeUserId`。
         */
        const val VERSION: Int = 2

        private const val PREF_VIEW_HISTORY = "view_history"
        private const val FAVORITE_KEY_PREFIX = "favorite_books_"
        private const val DOWNLOAD_HISTORY_KEY_PREFIX = "server_download_history_"

        private const val FIELD_FORMAT = "format"
        private const val FIELD_VERSION = "version"
        private const val FIELD_CREATED_AT = "createdAt"
        private const val FIELD_APP_VERSION_NAME = "appVersionName"
        private const val FIELD_APP_VERSION_CODE = "appVersionCode"
        private const val FIELD_PREFERENCES = "preferences"
        private const val FIELD_ACCOUNTS = "accounts"
        private const val FIELD_ACTIVE_USER_ID = "activeUserId"
        private const val FIELD_ACCOUNT = "account"
        private const val FIELD_KEY = "key"
        private const val FIELD_TYPE = "type"
        private const val FIELD_VALUE = "value"
        private const val FIELD_VALUES = "values"
        private const val FIELD_USER_ID = "userId"
        private const val FIELD_USER_KEY = "userKey"
        private const val FIELD_EMAIL = "email"
        private const val FIELD_NAME = "name"
        private const val FIELD_DOWNLOADS_LEFT = "downloadsLeft"

        /**
         * 解析明文 JSON。
         *
         * @throws BackupArchiveException.UnsupportedFormat 格式标识/版本/字段不合法。
         */
        fun parse(json: String): BackupSnapshot {
            val root = try {
                JSONObject(json)
            } catch (e: JSONException) {
                throw BackupArchiveException.UnsupportedFormat("invalid json")
            }

            if (root.optString(FIELD_FORMAT) != FORMAT) {
                throw BackupArchiveException.UnsupportedFormat("format")
            }
            val version = root.optInt(FIELD_VERSION, 0)
            if (version !in 1..VERSION) {
                throw BackupArchiveException.UnsupportedFormat("version $version")
            }

            val preferencesJson = root.optJSONArray(FIELD_PREFERENCES)
                ?: throw BackupArchiveException.UnsupportedFormat("missing preferences")
            val preferences = buildList {
                for (index in 0 until preferencesJson.length()) {
                    val obj = preferencesJson.optJSONObject(index)
                        ?: throw BackupArchiveException.UnsupportedFormat("preference[$index]")
                    add(parsePreference(obj, index))
                }
            }

            val accounts = buildList {
                val accountsJson = root.optJSONArray(FIELD_ACCOUNTS)
                if (accountsJson != null) {
                    for (index in 0 until accountsJson.length()) {
                        val obj = accountsJson.optJSONObject(index) ?: continue
                        parseAccount(obj)?.let(::add)
                    }
                } else {
                    // v1：只有一个 account 对象。
                    root.optJSONObject(FIELD_ACCOUNT)?.let { parseAccount(it)?.let(::add) }
                }
            }

            return BackupSnapshot(
                createdAt = root.optLong(FIELD_CREATED_AT, 0L),
                appVersionName = root.optString(FIELD_APP_VERSION_NAME),
                appVersionCode = root.optInt(FIELD_APP_VERSION_CODE, 0),
                preferences = preferences,
                accounts = accounts,
                activeUserId = root.optString(FIELD_ACTIVE_USER_ID).takeIf { it.isNotEmpty() }
                    ?: accounts.firstOrNull()?.userId,
            )
        }

        private fun parsePreference(obj: JSONObject, index: Int): BackupPreference {
            val key = obj.optString(FIELD_KEY)
            if (key.isEmpty()) {
                throw BackupArchiveException.UnsupportedFormat("preference[$index].key")
            }
            val type = BackupPreferenceType.fromWire(obj.optString(FIELD_TYPE))
                ?: throw BackupArchiveException.UnsupportedFormat("preference[$index].type")
            return when (type) {
                BackupPreferenceType.STRING_SET -> {
                    val valuesJson = obj.optJSONArray(FIELD_VALUES)
                        ?: throw BackupArchiveException.UnsupportedFormat("preference[$index].values")
                    BackupPreference(
                        key = key,
                        type = type,
                        values = (0 until valuesJson.length()).mapNotNull { valuesJson.optString(it) },
                    )
                }

                else -> BackupPreference(
                    key = key,
                    type = type,
                    value = obj.optString(FIELD_VALUE),
                )
            }
        }

        private fun parseAccount(obj: JSONObject): BackupAccount? {
            val userId = obj.optString(FIELD_USER_ID)
            val userKey = obj.optString(FIELD_USER_KEY)
            if (userId.isEmpty() || userKey.isEmpty()) return null
            return BackupAccount(
                userId = userId,
                userKey = userKey,
                email = obj.optString(FIELD_EMAIL),
                name = obj.optString(FIELD_NAME),
                downloadsLeft = if (obj.has(FIELD_DOWNLOADS_LEFT)) obj.optInt(FIELD_DOWNLOADS_LEFT) else null,
            )
        }
    }
}
