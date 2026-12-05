package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/** Rendering goes through the XWiki Rendering library, so the markup is the one the wiki produces. */
public class XWikiRenderingTest {

    private static String render(String source) throws Exception {
        return XWikiRendering.toXhtml(source, "xwiki/2.1");
    }

    @Test
    public void headingsGetTheWikiGeneratedIds() throws Exception {
        String html = render("= Title =\n\n== Sub section ==");
        assertTrue(html.contains("<h1 id=\"HTitle\" class=\"wikigeneratedid\"><span>Title</span></h1>"), html);
        assertTrue(html.contains("<h2 id=\"HSubsection\""), html);
    }

    @Test
    public void formattingListsAndTables() throws Exception {
        String html = render("**b** //i// __u__ --s-- ##m##\n\n* one\n** two\n\n|=A|=B\n|1|2");
        assertTrue(html.contains("<strong>b</strong>"), html);
        assertTrue(html.contains("<em>i</em>"), html);
        assertTrue(html.contains("<ins>u</ins>"), html);
        assertTrue(html.contains("<del>s</del>"), html);
        assertTrue(html.contains("<ul><li>one<ul><li>two</li></ul></li></ul>"), html);
        assertTrue(html.contains("<th scope=\"col\">A</th>"), html);
        assertTrue(html.contains("<td>2</td>"), html);
    }

    @Test
    public void messageBoxAndTocMacrosRunLikeOnTheWiki() throws Exception {
        String html = render("{{toc/}}\n\n= One =\n\n{{info}}Hello **you**{{/info}}\n\n"
                + "{{warning title=\"Careful\"}}Warn{{/warning}}\n\n{{box title=\"Box\"}}Inside{{/box}}");
        assertTrue(html.contains("<ul class=\"wikitoc\">"), html);
        assertTrue(html.contains("<a href=\"#HOne\">One</a>"), html);
        assertTrue(html.contains("<div class=\"box infomessage\">"), html);
        assertTrue(html.contains("<strong>you</strong>"), html);
        assertTrue(html.contains("<div class=\"box warningmessage\">"), html);
        assertTrue(html.contains("<div class=\"box-title\">Careful</div>"), html);
        assertTrue(html.contains("<div class=\"box-title\">Box</div>"), html);
    }

    @Test
    public void codeMacroIsHighlightedAndEscaped() throws Exception {
        String html = render("{{code language=\"java\"}}\nif (a < b) { return \"x\"; }\n{{/code}}");
        assertTrue(html.contains("<div class=\"box\"><div class=\"code\" data-language=\"java\">"), html);
        assertTrue(html.contains("<span class=\"code-keyword\">if</span>"), html);
        assertTrue(html.contains("a &lt; b"), html);
        assertTrue(html.contains("<span class=\"code-string\">&quot;x&quot;</span>"), html);
        assertFalse(html.contains("Unknown macro"), html);
    }

    @Test
    public void inlineCodeMacroStaysInTheParagraph() throws Exception {
        String html = render("Run {{code}}mvn test{{/code}} now.");
        assertTrue(html.contains("<p>Run <code class=\"code\">mvn test</code> now.</p>"), html);
    }

    @Test
    public void velocityShowsItsWikiTextWithoutDirectives() throws Exception {
        String html = render("{{velocity}}\n#set($x = 1)\n## comment\nHello **world**\n#if($x)\nShown\n#end\n{{/velocity}}");
        assertTrue(html.contains("<strong>world</strong>"), html);
        assertTrue(html.contains("Shown"), html);
        assertFalse(html.contains("#set"), html);
        assertFalse(html.contains("comment"), html);
    }

    @Test
    public void scriptMacrosAreReplacedByANotice() throws Exception {
        String html = render("{{groovy}}println 'secret'{{/groovy}}");
        assertTrue(html.contains("xwiki-viewer-script"), html);
        assertFalse(html.contains("secret"), html);
    }

    @Test
    public void htmlMacroKeepsItsMarkupButNotScripts() throws Exception {
        String html = render("{{html}}<p class=\"lead\">Hi <b>there</b></p><script>alert(1)</script>{{/html}}");
        assertTrue(html.contains("<b>there</b>"), html);
        assertFalse(html.contains("<script>alert"), html);
    }

    @Test
    public void rawHtmlInWikiTextIsEscaped() throws Exception {
        String html = render("<script>alert('x')</script>");
        assertFalse(html.contains("<script>"), html);
        assertTrue(html.contains("&lt;script&gt;"), html);
    }

    @Test
    public void imagesAndLinksKeepTheirReferences() throws Exception {
        String html = render("[[image:logo.png]] [[Docs>>https://example.test/a]] [[Main.Setup]]");
        assertTrue(html.contains("<img src=\"logo.png\""), html);
        assertTrue(html.contains("<a href=\"https://example.test/a\">Docs</a>"), html);
        assertTrue(html.contains("href=\"Main.Setup\""), html);
    }

    @Test
    public void unknownMacrosAreReportedLikeTheWiki() throws Exception {
        String html = render("{{include reference=\"Main.Other\"/}}");
        assertTrue(html.contains("xwikirenderingerror"), html);
        assertTrue(html.contains("include"), html);
    }

    @Test
    public void knownSyntaxesAreParsed() {
        assertTrue(XWikiRendering.canParse("xwiki/2.0"));
        assertTrue(XWikiRendering.canParse("xwiki/2.1"));
        assertFalse(XWikiRendering.canParse("markdown/1.2"));
        assertFalse(XWikiRendering.canParse(""));
    }
}
