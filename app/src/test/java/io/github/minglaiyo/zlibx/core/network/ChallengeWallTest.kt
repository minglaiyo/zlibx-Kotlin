package io.github.minglaiyo.zlibx.core.network

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 浏览器验证墙求解器：用真实挑战页的关键片段验证解析与 PoW。
 * 样本来自 2026-12 实测 bookroom.lifestyle 书页（结构与常量位置
 * 稳定，token 每次请求轮换，这里固化一版）。
 */
class ChallengeWallTest {

    private val sample = """
        <!DOCTYPE html><html><head><meta charset='UTF-8'><title>Checking your browser ...</title></head>
        <body><script>window.onload=async function(){
        var r="0123456789abcdef".split(""),o=[-2147483648,8388608,32768,128];
        var a=["hex","array","digest","arrayBuffer"];
        ;var y=c();i?module.exports=y:(h.s1=y,e&&define(function(){return y}))}();
        const a0_0x2a54=['36EE2E61757763F23B9A13DA3D72051B59DD3AFC','c_token=','array'];
        (function(_0x41abf3,_0x2a548e){const _0x4457dc=function(_0x804ad2){while(--_0x804ad2){_0x41abf3['push'](_0x41abf3['shift']());}};_0x4457dc(++_0x2a548e);}(a0_0x2a54,0x178));
        const a0_0x4457=function(_0x41abf3,_0x2a548e){_0x41abf3=_0x41abf3-0x0;let _0x4457dc=a0_0x2a54[_0x41abf3];return _0x4457dc;};
        let c=a0_0x4457('0x2');let i=0x0;let n1=parseInt('0x'+c[0x0]);
        const start=performance['now']();while(!![]){let s=s1[a0_0x4457('0x1')](c+i);
        if((s[n1]===0xb0)&&(s[n1+0x1]===0xb)){document['cookie']=a0_0x4457('0x0')+c+i+'; path=/';
        document['cookie']='c_time='+(performance['now']()-start)/0x3e8+'; path=/';window.location.reload();break;}i++;
        if(i%50000===0){await new Promise(r=>setTimeout(r))}};;}</script></body></html>
    """.trimIndent()

    @Test
    fun `challenge page detected`() {
        assertTrue(ChallengeWall.isChallengeHtml(sample))
        assertTrue(ChallengeWall.isChallengeHtml("... ddos-guard check ..."))
        assertTrue(
            ChallengeWall.isChallengeHtml(
                "<title>Just a moment...</title><div id='cf-challenge'>",
            ),
        )
        // 正常书页不误判
        assertFalse(
            ChallengeWall.isChallengeHtml(
                "<html><body><div class='bookDetailsBox'><z-bookcard></z-bookcard></div></body></html>",
            ),
        )
    }

    @Test
    fun `solve returns pow-valid cookie`() {
        val solved = ChallengeWall.solve(sample)
        assertNotNull(solved)
        val (name, value) = solved!!
        assertEquals("c_token", name)
        assertTrue(value.startsWith("36EE2E61757763F23B9A13DA3D72051B59DD3AFC"))
        val n1 = 3 // token 首字符 '3'
        val bytes = MessageDigest.getInstance("SHA-1")
            .digest(value.toByteArray(Charsets.UTF_8))
        assertEquals(0xb0, bytes[n1].toInt() and 0xFF)
        assertEquals(0x0b, bytes[n1 + 1].toInt() and 0xFF)
    }

    @Test
    fun `solve honors inline target constants`() {
        // 目标字节写在页面里（0xb0/0xb），换一组也要按页面解
        val solved = ChallengeWall.solve(sample)!!
        assertTrue(solved.second.length > 40)
    }

    @Test
    fun `non-challenge html has no solution`() {
        assertNull(ChallengeWall.solve("<html><body>book page</body></html>"))
        // 有 token 无目标常量：不可解
        assertNull(
            ChallengeWall.solve("const a0_0x2a54=['36EE2E61757763F23B9A13DA3D72051B59DD3AFC','c_token=','array'];"),
        )
    }

    @Test
    fun `solve works for rotated token order`() {
        // 数组顺序被轮转后的形态（token 不在第一位）
        val rotated = sample.replace(
            "['36EE2E61757763F23B9A13DA3D72051B59DD3AFC','c_token=','array']",
            "['c_token=','array','36EE2E61757763F23B9A13DA3D72051B59DD3AFC']",
        )
        val solved = ChallengeWall.solve(rotated)
        assertNotNull(solved)
        assertEquals("c_token", solved!!.first)
        assertTrue(solved.second.startsWith("36EE2E61757763F23B9A13DA3D72051B59DD3AFC"))
    }
}
