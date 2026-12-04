package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class XWikiCodeHighlighterTest {

    @Test
    public void javaKeywordsStringsAndComments() {
        String html = XWikiCodeHighlighter.highlight("public int x = 42; // note \"q\"\nString s = \"a<b\";", "java");
        assertTrue(html.contains("<span class=\"code-keyword\">public</span>"), html);
        assertTrue(html.contains("<span class=\"code-number\">42</span>"), html);
        assertTrue(html.contains("<span class=\"code-comment\">// note &quot;q&quot;</span>"), html);
        assertTrue(html.contains("<span class=\"code-string\">&quot;a&lt;b&quot;</span>"), html);
        assertFalse(html.contains("<b"), html);
    }

    @Test
    public void xmlTagsAndAttributes() {
        String html = XWikiCodeHighlighter.highlight("<a href=\"x\">t</a><!-- c -->", "xml");
        assertTrue(html.contains("<span class=\"code-keyword\">&lt;a</span>"), html);
        assertTrue(html.contains("<span class=\"code-attribute\">href</span>"), html);
        assertTrue(html.contains("<span class=\"code-string\">&quot;x&quot;</span>"), html);
        assertTrue(html.contains("<span class=\"code-comment\">&lt;!-- c --&gt;</span>"), html);
    }

    @Test
    public void sqlKeywordsIgnoreCase() {
        String html = XWikiCodeHighlighter.highlight("SELECT id FROM t -- all", "sql");
        assertTrue(html.contains("<span class=\"code-keyword\">SELECT</span>"), html);
        assertTrue(html.contains("<span class=\"code-keyword\">FROM</span>"), html);
        assertTrue(html.contains("<span class=\"code-comment\">-- all</span>"), html);
    }

    @Test
    public void hashIsACommentOnlyWhereTheLanguageSaysSo() {
        assertTrue(XWikiCodeHighlighter.highlight("# setup\necho hi", "bash").contains("code-comment"));
        String java = XWikiCodeHighlighter.highlight("int a = b # c;", "java");
        assertFalse(java.contains("code-comment"), java);
    }

    @Test
    public void unknownLanguageIsOnlyEscaped() {
        assertEquals(XWikiCodeHighlighter.highlight("if <x> & y", "none"), "if &lt;x&gt; &amp; y");
    }
}
