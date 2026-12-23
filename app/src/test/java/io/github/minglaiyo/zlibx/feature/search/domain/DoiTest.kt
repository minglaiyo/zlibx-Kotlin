package io.github.minglaiyo.zlibx.feature.search.domain

import io.github.minglaiyo.zlibx.feature.search.data.EapiBookJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoiTest {

    @Test
    fun `bare doi recognized`() {
        assertTrue(Doi.isDoi("10.1038/nature12373"))
        assertTrue(Doi.isDoi("10.1000/xyz+123/abc"))
        assertFalse(Doi.isDoi("9787040012345"))
        assertFalse(Doi.isDoi("nature12373"))
    }

    @Test
    fun `resolver link unwrapped`() {
        assertEquals("10.1038/nature12373", Doi.articleQuery("https://doi.org/10.1038/nature12373"))
        assertEquals("10.1038/nature12373", Doi.articleQuery("http://dx.doi.org/10.1038/nature12373"))
    }

    @Test
    fun `non doi query untouched`() {
        assertEquals("machine learning", Doi.articleQuery("machine learning"))
        assertEquals("https://example.com/10.1038/x", Doi.articleQuery("https://example.com/10.1038/x"))
    }

    @Test
    fun `article identifier parsed as doi, isbn not`() {
        val article = EapiBookJson.parseBook(
            JSONObject("""{"id":1,"title":"Paper","identifier":"10.1038/nature12373"}"""),
        )
        assertEquals("10.1038/nature12373", article.doi)
        val book = EapiBookJson.parseBook(
            JSONObject("""{"id":2,"title":"Book","identifier":"9787040012345"}"""),
        )
        assertNull(book.doi)
    }
}
