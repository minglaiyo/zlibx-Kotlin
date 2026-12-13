package io.github.minglaiyo.zlibx.core.network

import okhttp3.Dns
import okhttp3.dnsoverhttps.DnsOverHttps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * DohDns 的源链行为：失败/空结果换下一源、全失败抛 UnknownHostException、
 * 默认链三级。不触碰真实网络（DoH 源用 fake 替身）。
 */
class DohDnsTest {

    private val loopback: List<InetAddress> = listOf(InetAddress.getByName("127.0.0.1"))

    private fun failingDns(name: String, counter: MutableList<String>): Dns =
        object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                counter.add(name)
                throw UnknownHostException("$name failed")
            }
        }

    @Test
    fun `falls through failing sources to the working one`() {
        val calls = mutableListOf<String>()
        val dns = DohDns(
            listOf(
                failingDns("doh1", calls),
                failingDns("doh2", calls),
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        calls.add("system")
                        return loopback
                    }
                },
            ),
        )
        val result = dns.lookup("example.invalid")
        assertEquals(loopback, result)
        // 两个 DoH 源都失败后落到系统 DNS。
        assertEquals(listOf("doh1", "doh2", "system"), calls)
    }

    @Test
    fun `skips sources that return an empty answer`() {
        val dns = DohDns(
            listOf(
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> = emptyList()
                },
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> = loopback
                },
            ),
        )
        assertEquals(loopback, dns.lookup("example.invalid"))
    }

    @Test
    fun `throws UnknownHostException when every source fails`() {
        val calls = mutableListOf<String>()
        val dns = DohDns(
            listOf(failingDns("doh1", calls), failingDns("doh2", calls)),
        )
        try {
            dns.lookup("example.invalid")
            fail("expected UnknownHostException")
        } catch (expected: UnknownHostException) {
            assertEquals(listOf("doh1", "doh2"), calls)
        }
    }

    @Test
    fun `default chain is alidns-tencent-cf-google-system`() {
        val dns = DohDns.createDefault()
        assertEquals(5, dns.sources.size)
        // 前四级必须是 DoH 实现，国内可达源（阿里/腾讯）在最前，兜底系统解析。
        assertTrue(dns.sources[0] is DnsOverHttps)
        assertTrue(dns.sources[1] is DnsOverHttps)
        assertTrue(dns.sources[2] is DnsOverHttps)
        assertTrue(dns.sources[3] is DnsOverHttps)
        assertTrue(dns.sources[4] === Dns.SYSTEM)
    }
}
