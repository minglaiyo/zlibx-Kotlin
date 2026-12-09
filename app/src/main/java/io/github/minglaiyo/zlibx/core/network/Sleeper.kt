package io.github.minglaiyo.zlibx.core.network

/** 可注入的睡眠口：生产走 [ThreadSleeper]，单测注入记录实现而不真睡。 */
fun interface Sleeper {
    fun sleep(millis: Long)
}

object ThreadSleeper : Sleeper {
    override fun sleep(millis: Long) {
        Thread.sleep(millis)
    }
}
