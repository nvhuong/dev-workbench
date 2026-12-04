package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class XWikiRendererTest {

    private static String body(String source) {
        return XWikiRenderer.renderBody(source, null);
    }

    @Test
    public void headingsUseEqualsSignsAsLevel() {
        assertEquals(body("= Title ="), "<h1>Title</h1>\n");
        assertEquals(body("=== Section ==="), "<h3>Section</h3>\n");
        assertEquals(body("====== Deep ======"), "<h6>Deep</h6>\n");
    }

    @Test
    public void inlineFormattingAndLineBreaks() {
        assertEquals(body("**bold** //italic// __under__ --gone-- ##mono##"),
                "<p><strong>bold</strong> <em>italic</em> <u>under</u> <s>gone</s> <code>mono</code></p>\n");
        assertEquals(body("line one\\\\line two"), "<p>line one<br/>line two</p>\n");
    }

    @Test
    public void linksKeepSlashesInsideUrls() {
        String html = body("[[Docs>>https://example.test/a//b?x=1]] and [[https://example.test]]");
        assertTrue(html.contains("<a href=\"https://example.test/a//b?x=1\">Docs</a>"), html);
        assertTrue(html.contains("<a href=\"https://example.test\">https://example.test</a>"), html);
        assertFalse(html.contains("<em>"), "// inside a URL must not become italics: " + html);
    }

    @Test
    public void wikiPageLinksAreShownAsText() {
        String html = body("See [[Main.Home>>Main.Home]].");
        assertTrue(html.contains("<span class=\"ref\" style=\"color:#334155\">Main.Home</span>"), html);
        assertFalse(html.contains("href"), html);
    }

    @Test
    public void nestedBulletAndNumberedLists() {
        String html = body("* one\n** one a\n** one b\n* two\n\n1. first\n1.1. first sub\n1. second");
        assertTrue(html.contains("<ul>\n<li>one"), html);
        assertTrue(html.contains("<ul>\n<li>one a"), html);
        assertTrue(html.contains("<li>one b"), html);
        assertTrue(html.contains("<li>two"), html);
        assertTrue(html.contains("<ol>\n<li>first"), html);
        assertTrue(html.contains("<li>first sub"), html);
        assertTrue(html.contains("<li>second"), html);
        assertEquals(count(html, "<ul>"), count(html, "</ul>"), html);
        assertEquals(count(html, "<ol>"), count(html, "</ol>"), html);
    }

    @Test
    public void tablesWithHeaderRow() {
        String html = body("|=Name|=Type\n|a|int\n|b|text");
        assertTrue(html.contains("<thead><tr><th>Name</th><th>Type</th></tr></thead>"), html);
        assertTrue(html.contains("<td>a</td><td>int</td>"), html);
    }

    @Test
    public void codeMacroIsEscapedAndNotInterpreted() {
        String html = body("{{code language=\"java\"}}\nif (a < b) { **not bold** }\n{{/code}}");
        assertTrue(html.contains("<code class=\"language-java\">if (a &lt; b) { **not bold** }</code></pre>"), html);
        assertFalse(html.contains("<strong>"), html);
    }

    @Test
    public void calloutMacrosWrapTheirContent() {
        String html = body("{{warning title=\"Careful\"}}\nDo **not** delete.\n{{/warning}}");
        assertTrue(html.contains("<div class=\"callout callout-warning\" style=\""), html);
        assertTrue(html.contains("<div class=\"callout-title\" style=\"font-weight:bold\">Careful</div>"), html);
        assertTrue(html.contains("<p>Do <strong>not</strong> delete.</p>"), html);
    }

    @Test
    public void calloutOnOneLineKeepsItsText() {
        String html = body("{{warning}}Chạy lệnh trước khi bắt đầu.{{/warning}}");
        assertTrue(html.contains("<div class=\"callout callout-warning\" style=\""), html);
        assertTrue(html.contains("Chạy lệnh trước khi bắt đầu."), html);
        assertFalse(html.contains("{{/warning}}"), html);
    }

    @Test
    public void textBeforeClosingTagIsKept() {
        String html = body("{{info}}\nFirst line\nlast words{{/info}}");
        assertTrue(html.contains("First line"), html);
        assertTrue(html.contains("last words"), html);
    }

    @Test
    public void rawHtmlFromPagesIsEscaped() {
        String html = body("<script>alert('x')</script> plain");
        assertFalse(html.contains("<script>"), html);
        assertTrue(html.contains("&lt;script&gt;"), html);
    }

    @Test
    public void escapedCharactersAreLiteral() {
        assertEquals(body("use ~**stars~** here"), "<p>use **stars** here</p>\n");
        assertEquals(body("{{{**raw** code}}}"), "<p><code>**raw** code</code></p>\n");
    }

    @Test
    public void imagesResolveOnlyInsideThePageFolder() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-images");
        Files.write(folder.resolve("logo.png"), new byte[]{1, 2, 3});
        String html = XWikiRenderer.renderBody("[[image:logo.png]] [[image:../secret.png]]", folder);
        assertTrue(html.contains("<img src=\"" + folder.resolve("logo.png").toUri() + "\" alt=\"logo.png\"/>"), html);
        assertTrue(html.contains("<span class=\"missing\" style=\"color:#dc2626\">../secret.png</span>"), html);
    }

    @Test
    public void unknownMacrosAreMarkedNotRendered() {
        String html = body("{{toc/}}\n\n{{velocity}}hidden{{/velocity}}");
        assertFalse(html.contains("toc"), html);
        // velocity is shown as source code, so its body is visible but never executed
        assertTrue(html.contains("<code>hidden</code></pre>"), html);
    }

    @Test
    public void fullDocumentHasStyles() {
        String page = XWikiRenderer.render("= Hi =", null);
        assertTrue(page.startsWith("<!DOCTYPE html>"));
        assertTrue(page.contains("<h1>Hi</h1>"));
        assertTrue(page.contains("<style>"));
    }

    private static int count(String text, String needle) {
        int count = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length())) count++;
        return count;
    }
}
