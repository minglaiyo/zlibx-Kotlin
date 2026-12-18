package io.github.minglaiyo.zlibx.core.common

import java.util.Locale

/**
 * 书籍语言名本地化（信达雅版）：eAPI 返回的语言是英文名或代码
 * （"Chinese" / "ru" / "zho"），卡片副行、详情标签、出版信息统一
 * 显示简洁中文名；认不出的代码交给 Locale 显示名兜底，再不行原样返回。
 *
 * 本 App 界面为中文优先（对照原版 zlibx 的硬编码中文筛选项），语言名
 * 一律转中文，不做按界面语言切换的二次分支。
 */
object BookLanguages {

    /** 英文/代码/别名 → 简洁中文名。 */
    private val table: Map<String, String> = mapOf(
        "chinese" to "中文", "zh" to "中文", "zh-cn" to "中文",
        "zh-tw" to "繁体中文", "zh-hant" to "繁体中文", "zh-hans" to "中文",
        "chi" to "中文", "zho" to "中文", "中文" to "中文",
        "traditional chinese" to "繁体中文", "simplified chinese" to "中文",
        "english" to "英语", "en" to "英语", "eng" to "英语",
        "japanese" to "日语", "ja" to "日语", "jpn" to "日语",
        "korean" to "韩语", "ko" to "韩语", "kor" to "韩语",
        "french" to "法语", "fr" to "法语", "fra" to "法语", "fre" to "法语",
        "german" to "德语", "de" to "德语", "deu" to "德语", "ger" to "德语",
        "spanish" to "西班牙语", "es" to "西班牙语", "spa" to "西班牙语",
        "russian" to "俄语", "ru" to "俄语", "rus" to "俄语",
        "italian" to "意大利语", "it" to "意大利语", "ita" to "意大利语",
        "portuguese" to "葡萄牙语", "pt" to "葡萄牙语", "por" to "葡萄牙语",
        "arabic" to "阿拉伯语", "ar" to "阿拉伯语", "ara" to "阿拉伯语",
        "hindi" to "印地语", "hi" to "印地语", "hin" to "印地语",
        "dutch" to "荷兰语", "nl" to "荷兰语", "nld" to "荷兰语", "dut" to "荷兰语",
        "polish" to "波兰语", "pl" to "波兰语", "pol" to "波兰语",
        "turkish" to "土耳其语", "tr" to "土耳其语", "tur" to "土耳其语",
        "ukrainian" to "乌克兰语", "uk" to "乌克兰语", "ukr" to "乌克兰语",
        "vietnamese" to "越南语", "vi" to "越南语", "vie" to "越南语",
        "thai" to "泰语", "th" to "泰语", "tha" to "泰语",
        "indonesian" to "印尼语", "id" to "印尼语", "ind" to "印尼语",
        "swedish" to "瑞典语", "sv" to "瑞典语", "swe" to "瑞典语",
        "norwegian" to "挪威语", "no" to "挪威语", "nor" to "挪威语",
        "danish" to "丹麦语", "da" to "丹麦语", "dan" to "丹麦语",
        "finnish" to "芬兰语", "fi" to "芬兰语", "fin" to "芬兰语",
        "greek" to "希腊语", "el" to "希腊语", "gre" to "希腊语", "ell" to "希腊语",
        "hebrew" to "希伯来语", "he" to "希伯来语", "heb" to "希伯来语",
        "hungarian" to "匈牙利语", "hu" to "匈牙利语", "hun" to "匈牙利语",
        "czech" to "捷克语", "cs" to "捷克语", "cze" to "捷克语", "ces" to "捷克语",
        "romanian" to "罗马尼亚语", "ro" to "罗马尼亚语", "ron" to "罗马尼亚语", "rum" to "罗马尼亚语",
        "bulgarian" to "保加利亚语", "bg" to "保加利亚语", "bul" to "保加利亚语",
        "serbian" to "塞尔维亚语", "sr" to "塞尔维亚语", "srp" to "塞尔维亚语",
        "croatian" to "克罗地亚语", "hr" to "克罗地亚语", "hrv" to "克罗地亚语",
        "persian" to "波斯语", "fa" to "波斯语", "fas" to "波斯语", "per" to "波斯语",
        "bengali" to "孟加拉语", "bn" to "孟加拉语", "ben" to "孟加拉语",
        "urdu" to "乌尔都语", "ur" to "乌尔都语", "urd" to "乌尔都语",
        "tamil" to "泰米尔语", "ta" to "泰米尔语", "tam" to "泰米尔语",
        "malay" to "马来语", "ms" to "马来语", "msa" to "马来语", "may" to "马来语",
        "latin" to "拉丁语", "la" to "拉丁语", "lat" to "拉丁语",
        "multiple" to "多语种", "multi" to "多语种",
    )

    /**
     * 本地化语言名：空白返回 null（可直接进 listOfNotNull）；
     * 表内命中返回中文名；2-3 字母代码用 Locale 中文显示名兜底
     * （如 sv → 瑞典语）；其余原样返回。
     */
    fun localized(raw: String?): String? {
        val trimmed = raw?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
        val key = trimmed.lowercase(Locale.ROOT)
        table[key]?.let { return it }
        if (key.length in 2..3 && key.all { it.isLetter() }) {
            val display = Locale.forLanguageTag(key).getDisplayLanguage(Locale.CHINESE)
            if (display.isNotBlank() && !display.equals(key, ignoreCase = true)) return display
        }
        return trimmed
    }
}
