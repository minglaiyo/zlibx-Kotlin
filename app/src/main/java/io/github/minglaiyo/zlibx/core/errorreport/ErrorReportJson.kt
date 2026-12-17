package io.github.minglaiyo.zlibx.core.errorreport

import org.json.JSONArray
import org.json.JSONObject

/**
 * 错误报告的 JSON 编解码（org.json，无反射，R8 下无需额外 keep 规则）。
 * 单条报告一个文件，字段向前兼容：新增字段用 opt* 读取并给默认值。
 */
internal object ErrorReportJson {

    fun encode(report: ErrorReport): String = JSONObject().apply {
        put("id", report.id)
        put("timestamp", report.timestamp)
        put("lastTimestamp", report.lastTimestamp)
        put("occurrenceCount", report.occurrenceCount)
        put("severity", report.severity.name)
        put("category", report.category.name)
        put("source", report.source)
        put("message", report.message)
        put("stackTrace", report.stackTrace)
        put("fingerprint", report.fingerprint)
        put("appVersion", report.appVersion)
        put("versionCode", report.versionCode)
        put("androidVersion", report.androidVersion)
        put("device", report.device)
        put("networkState", report.networkState ?: JSONObject.NULL)
        put("extras", JSONObject().apply {
            report.extras.forEach { (key, value) -> put(key, value) }
        })
        put("breadcrumbs", JSONArray().apply {
            report.breadcrumbs.forEach { crumb ->
                put(JSONObject().apply {
                    put("timestamp", crumb.timestamp)
                    put("category", crumb.category)
                    put("message", crumb.message)
                })
            }
        })
    }.toString()

    fun decode(raw: String): ErrorReport? = runCatching {
        val json = JSONObject(raw)
        ErrorReport(
            id = json.optString("id").ifBlank { return null },
            timestamp = json.optLong("timestamp", 0L),
            lastTimestamp = json.optLong("lastTimestamp", json.optLong("timestamp", 0L)),
            occurrenceCount = json.optInt("occurrenceCount", 1).coerceAtLeast(1),
            severity = ErrorSeverity.fromName(json.optString("severity")),
            category = ErrorCategory.fromName(json.optString("category")),
            source = json.optString("source"),
            message = json.optString("message"),
            stackTrace = json.optString("stackTrace"),
            fingerprint = json.optString("fingerprint"),
            appVersion = json.optString("appVersion"),
            versionCode = json.optInt("versionCode", 0),
            androidVersion = json.optString("androidVersion"),
            device = json.optString("device"),
            networkState = if (json.isNull("networkState")) null else json.optString("networkState"),
            extras = parseExtras(json.optJSONObject("extras")),
            breadcrumbs = parseBreadcrumbs(json.optJSONArray("breadcrumbs")),
        )
    }.getOrNull()

    private fun parseExtras(json: JSONObject?): Map<String, String> {
        if (json == null) return emptyMap()
        val result = LinkedHashMap<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = json.optString(key)
        }
        return result
    }

    private fun parseBreadcrumbs(array: JSONArray?): List<ErrorBreadcrumb> {
        if (array == null) return emptyList()
        val result = ArrayList<ErrorBreadcrumb>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            result += ErrorBreadcrumb(
                timestamp = item.optLong("timestamp", 0L),
                category = item.optString("category"),
                message = item.optString("message"),
            )
        }
        return result
    }
}
