package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;
import org.w3c.dom.Document;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class XWikiHtmlTest {

    @Test
    public void pageHasTitlePathAndWikiStyles() {
        String page = XWikiHtml.page("A <b> title", "Main / Sub", "<p>x</p>");
        assertTrue(page.contains("<h1>A &lt;b&gt; title</h1>"), page);
        assertTrue(page.contains("<div id=\"document-path\">Main / Sub</div>"), page);
        assertTrue(page.contains("<div id=\"xwikicontent\"><p>x</p></div>"), page);
        assertTrue(page.contains(".infomessage"), page);
    }

    @Test
    public void renderedPagesParseAsXml() throws Exception {
        String body = XWikiRendering.toXhtml("> quote\n\n{{info}}Note{{/info}}", "xwiki/2.1");
        assertTrue(body.contains("&nbsp;"), "the XWiki renderer writes &nbsp;, which XML does not define: " + body);
        Document document = XWikiBrowser.parse(XWikiHtml.page("T", "", body));
        assertEquals(document.getDocumentElement().getLocalName(), "html");
    }

    @Test
    public void messageIconsBecomeLocalImages() {
        String html = XWikiHtml.withIcons("<img src=\"icon:information\"/><img src=\"icon:error\"/>");
        assertFalse(html.contains("icon:"), html);
        assertTrue(Files.exists(XWikiHtml.icon("information")));
        assertEquals(XWikiHtml.iconKind("information"), "info");
        assertEquals(XWikiHtml.iconKind("error"), "warning");
        assertEquals(XWikiHtml.iconKind("cross"), "error");
        assertEquals(XWikiHtml.iconKind("accept"), "success");
    }

    @Test
    public void malformedMarkupIsRepaired() {
        Document document = XWikiBrowser.parse("<html><body><p>open<br></body></html>");
        assertNotNull(document.getDocumentElement());
    }

    @Test
    public void zoomScalesOnlyTheStyleSheet() {
        String page = "<html><head><style>body { font-size: 14px; padding: 10px 2px; }</style></head>"
                + "<body><img width=\"96px\"/></body></html>";
        String zoomed = XWikiBrowser.scaled(page, 2.0);
        assertTrue(zoomed.contains("font-size: 28.0px; padding: 20.0px 4.0px;"), zoomed);
        assertTrue(zoomed.contains("width=\"96px\""), zoomed);
        assertEquals(XWikiBrowser.scaled(page, 1.0), page);
    }

    @Test
    public void browserComponentShowsAPage() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-browser");
        XWikiBrowser browser = new XWikiBrowser(XWikiHtml.page("T", "", "<p>Hello</p>"), folder, link -> { });
        browser.zoomIn();
        assertTrue(browser.scale() > 1.0);
        browser.resetZoom();
        assertEquals(browser.scale(), 1.0);
    }
}
