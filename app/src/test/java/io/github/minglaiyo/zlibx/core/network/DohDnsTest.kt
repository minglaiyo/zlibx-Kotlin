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
 * DohDns 的多源行为：并发查询全部源、污染假 IP 剔除、共识 IP 优先、
 * 全失败抛 UnknownHostException、默认链五级。不触碰真实网络
 * （DoH 源用 fake 替身）。
 */
class DohDnsTest {

    private val loopback: List<InetAddress> = listOf(InetAddress.getByName("127.0.0.1"))

    private fun dnsOf(vararg addresses: InetAddress): Dns =
        object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = addresses.toList()
        }

    private fun failingDns(name: String, counter: MutableList<String>): Dns =
        object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                counter.add(name)
                throw UnknownHostException("$name failed")
            }
        }

    private fun ip(v4: String): InetAddress = InetAddress.getByName(v4)

    @Test
    fun `uses the clean answer when earlier sources fail`() {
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
        // 干净的 system 源必须被调用到；前两个 DoH 源失败后不影响结果。
        // （不逐一断言三个源都被调用：查询按"先到先得"限时汇总，线程池
        // 忙时排队的源可能在预算内没机会执行——那是实现细节，不是契约。）
        assertTrue("system" in calls)
    }

    @Test
    fun `filters known poison addresses out of answers`() {
        // 阿里对 z-library.sk 的实测假 IP 31.13.68.169（Facebook 段）。
        val dns = DohDns(
            listOf(dnsOf(ip("31.13.68.169")), dnsOf(ip("216.146.31.1"))),
        )
        try {
            dns.lookup("z-library.sk")
            fail("expected UnknownHostException: both answers are poison")
        } catch (expected: UnknownHostException) {
            // 全部结果是污染段 → 无可用地址。
        }
    }

    @Test
    fun `keeps clean answers mixed with poison ones`() {
        val dns = DohDns(
            listOf(dnsOf(ip("31.13.68.169"), ip("104.21.16.166"))),
        )
        val result = dns.lookup("bookroom.lifestyle")
        assertEquals(listOf(ip("104.21.16.166")), result)
    }

    @Test
    fun `prefers consensus answers across sources`() {
        // 真地址两个源一致；污染/边缘地址只有一个源给出。
        val dns = DohDns(
            listOf(
                dnsOf(ip("31.13.68.169"), ip("104.21.16.166")),
                dnsOf(ip("104.21.16.166")),
                dnsOf(ip("172.67.214.220")),
            ),
        )
        val result = dns.lookup("bookroom.lifestyle")
        // 有共识时只返回共识地址：假 IP 随机注入，多源一致几乎必然为真。
        assertEquals(listOf(ip("104.21.16.166")), result)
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
            // 至少一个源被实际查询过即可（同上：池忙时排队源可能被限时取消）。
            assertTrue(calls.isNotEmpty())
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

    @Test
    fun `poison ranges are classified correctly`() {
        assertTrue(DohDns.isPoisonAddress(ip("31.13.68.169")))
        assertTrue(DohDns.isPoisonAddress(ip("104.244.46.185")))
        assertTrue(DohDns.isPoisonAddress(ip("128.242.240.212")))
        assertTrue(DohDns.isPoisonAddress(ip("216.146.31.1")))
        assertTrue(DohDns.isPoisonAddress(ip("45.148.10.8")))
        assertTrue(DohDns.isPoisonAddress(ip("23.225.141.210")))
        // 真实 CF CDN 与常规公网地址不在污染段。
        assertTrue(!DohDns.isPoisonAddress(ip("104.21.16.166")))
        assertTrue(!DohDns.isPoisonAddress(ip("172.67.214.220")))
        assertTrue(!DohDns.isPoisonAddress(ip("1.1.1.1")))
    }
}
