package com.jotadev.pintdown.core

import com.jotadev.pintdown.core.extract.ShareList
import com.jotadev.pintdown.core.model.ErrorCode
import com.jotadev.pintdown.core.model.Pin
import com.jotadev.pintdown.core.model.PinId
import com.jotadev.pintdown.core.model.PinException
import com.jotadev.pintdown.core.url.PinReference
import com.jotadev.pintdown.core.url.PinUrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class PinUrlParserTest {
    private fun id(input: String) = (PinUrlParser.parse(input) as PinReference.Direct).id.value

    private fun rejects(input: String) {
        try {
            PinUrlParser.parse(input); fail("accepted $input")
        } catch (e: PinException) {
            assertEquals(ErrorCode.INVALID_URL, e.code)
        }
    }

    @Test fun pinLinks() {
        assertEquals("798403840257153607", id("https://www.pinterest.com/pin/798403840257153607/"))
        assertEquals("1090082284842564108", id("https://www.pinterest.com/pin/1090082284842564108/?utm_source=x"))
        assertEquals("123456", id("es.pinterest.com/pin/nice-title--123456/"))
        assertEquals("123456", id("https://pinterest.co.uk/pin/123456"))
        assertEquals("123456789", id("123456789"))
        assertEquals("555555", id("Check out this Pin! https://www.pinterest.com/pin/555555/ cool"))
    }

    @Test fun shortLinks() {
        val ref = PinUrlParser.parse("Look https://pin.it/AbC_12-x") as PinReference.ShortLink
        assertEquals("https://pin.it/AbC_12-x", ref.url)
    }

    @Test fun multiPinShareLinksKeepOnlyTheShareId() {
        val ref = PinUrlParser.parse("https://www.pinterest.com/multi-pin-share/123456789012345678/?invite_code=abc&sender=1")
        // The invite code and the sender never leave the input: only the numeric ID is kept.
        assertEquals(PinReference.MultiShare(PinId.parse("123456789012345678")!!), ref)
        val pin = Pin(PinId.parse("123456789012345678")!!, null, null, emptyList(), isShare = true)
        assertEquals("https://www.pinterest.com/multi-pin-share/123456789012345678/", pin.pageUrl)
        // Restoring the screen parses the page URL again and lands on the same share.
        assertEquals(ref, PinUrlParser.parse(pin.pageUrl))
    }

    @Test fun shareListReadsOnlyValidPinIds() {
        val json = """{"resource_response":{"status":"success","endpoint_name":"v3_get_multipinshare","data":{
            "owner":{"id":"1","type":"user"},
            "pins":[{"id":"710583647509528407","type":"pin"},{"id":"956733514608160537","type":"pin"},
                    {"id":"710583647509528407","type":"pin"},{"id":"../etc","type":"pin"},{"id":"42","type":"board"},
                    {"id":"122300946120971990"}]}}}"""
        assertEquals(
            listOf("710583647509528407", "956733514608160537", "122300946120971990"),
            ShareList.pinIds(json).map { it.value },
        )
        assertEquals(emptyList<PinId>(), ShareList.pinIds("""{"resource_response":{"status":"failure","data":null}}"""))
        assertEquals(emptyList<PinId>(), ShareList.pinIds("<html>blocked</html>"))
    }

    @Test fun rejectsLookAlikesAndJunk() {
        rejects("")
        rejects("https://evilpinterest.com/pin/123456/")
        rejects("https://pinterest.com.evil.io/pin/123456/")
        rejects("https://user:pass@pinterest.com/pin/123456/")
        rejects("https://www.pinterest.com:8443/pin/123456/")
        rejects("https://www.pinterest.com/ideas/")
        rejects("https://example.com/pin/123456")
        rejects("x".repeat(3000))
    }
}
