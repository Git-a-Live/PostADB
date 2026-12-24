package com.gitalive.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TooltipHtmlTest {

    @Test
    fun returnsNullForNullOrEmptyTooltip() {
        assertNull(htmlTooltip(null))
        assertNull(htmlTooltip(""))
    }

    @Test
    fun escapesMarkupAndPreservesLineBreaks() {
        assertEquals(
            "<html>a &lt;b&gt; &amp; &quot;c&quot;</html>",
            htmlTooltip("a <b> & \"c\"")
        )
        assertEquals(
            "<html>line1<br>line2<br>line3</html>",
            htmlTooltip("line1\r\nline2\nline3")
        )
    }
}
