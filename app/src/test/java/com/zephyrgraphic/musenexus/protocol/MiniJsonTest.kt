package com.zephyrgraphic.musenexus.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MiniJsonTest {

    @Test
    fun parsesAndSerializesNestedJsonCleanly() {
        val raw = """{"ok":true,"count":42,"ratio":3.5,"msg":"Halo \"Muse\"\nBaris 2","arr":[1,null,false]}"""
        val parsed = MiniJson.parseOrNull(raw)?.asObj()
        assertNotNull(parsed)
        assertEquals(true, parsed!!.bool("ok"))
        assertEquals(42L, parsed.long("count"))
        assertEquals(3.5, parsed.num("ratio")!!, 0.0001)
        assertEquals("Halo \"Muse\"\nBaris 2", parsed.str("msg"))
        assertEquals(3, parsed.arr("arr")?.items?.size)

        val reparsed = MiniJson.parseOrNull(parsed.toJsonString())?.asObj()
        assertEquals(parsed.str("msg"), reparsed?.str("msg"))
        assertEquals(42L, reparsed?.long("count"))
    }

    @Test
    fun parsesMuseRscSubscriptionQuotaAndNoiseUrl() {
        val nowSec = 1_750_000_000L
        val rsc = """
            0:["${'$'}","${'$'}L1",null,{}]
            1:{"subscription":{"subscriptionType":"PAID","tier":{"name":"Plus"},"usage":{"state":"ACTIVE","percentUsed":37.6,"quotaStatus":"NORMAL","resetsAt":${nowSec + 7200}},"topupBalance":30,"topupTotal":100}}
        """.trimIndent()
        val status = MuseProtocolParser.parseMuseSubscriptionRsc(rsc, nowEpochSec = nowSec)
        assertNotNull(status)
        assertEquals(62, status!!.remainingPercent) // 100 - round(37.6)=38 => 62%
        assertEquals("Sisa 62%", status.quotaText)
        assertEquals("Reset ~2 jam lagi", status.resetText)
        assertEquals("Ekstra sisa 30%", status.extraQuotaText)

        assertEquals(
            "wss://us-east.metaaivm.com/v1/noise",
            MuseProtocolParser.resolveNoiseWsUrl("https://us-east.metaaivm.com")
        )
        assertEquals(
            "wss://gw2.metaaivm.com:8443/v1/noise",
            MuseProtocolParser.resolveNoiseWsUrl("gw2.metaaivm.com:8443")
        )
        assertEquals(
            MuseProtocolParser.DEFAULT_MUSE_NOISE_WS,
            MuseProtocolParser.resolveNoiseWsUrl("10.0.0.5:8080")
        )

        val js = """var x=createServerReference("40e0249eeae158685b6a8d0c3b203f53dd4f2c7d63",callServer,"fetchSubscriptionAction");"""
        assertEquals(
            "40e0249eeae158685b6a8d0c3b203f53dd4f2c7d63",
            MuseProtocolParser.extractSubActionIdFromScript(js)
        )
        assertNull(MuseProtocolParser.extractSubActionIdFromScript("no reference here"))
    }
}
