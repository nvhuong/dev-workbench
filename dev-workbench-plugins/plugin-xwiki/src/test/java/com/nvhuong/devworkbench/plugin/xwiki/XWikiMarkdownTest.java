package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class XWikiMarkdownTest {

    private static String markdown(String wiki) throws Exception {
        return XWikiMarkdown.fromXhtml(XWikiRendering.toTextXhtml(wiki, "xwiki/2.1"));
    }

    @Test
    public void headingsParagraphsAndFormatting() throws Exception {
        String md = markdown("= Title =\n\nSome **bold** and //italic// with ##mono## and --gone--.\n\n== Sub ==");
        assertTrue(md.contains("# Title\n\n"), md);
        assertTrue(md.contains("Some **bold** and *italic* with `mono` and ~~gone~~."), md);
        assertTrue(md.contains("## Sub"), md);
    }

    @Test
    public void nestedListsAndDefinitions() throws Exception {
        String md = markdown("* one\n** one a\n* two\n\n1. first\n1. second\n\n; Term\n: Meaning");
        assertTrue(md.contains("- one\n  - one a\n- two"), md);
        assertTrue(md.contains("1. first\n2. second"), md);
        assertTrue(md.contains("**Term**\n: Meaning"), md);
    }

    @Test
    public void tablesBecomePipeTables() throws Exception {
        String md = markdown("|=Name|=Type\n|id|long\n|a|b~|c");
        assertTrue(md.contains("| Name | Type |\n| --- | --- |\n| id | long |\n| a | b\\|c |"), md);
    }

    @Test
    public void linksImagesAndAnchors() throws Exception {
        String md = markdown("[[Docs>>https://example.test/a]] [[Main.Setup]] [[image:logo.png]]");
        assertTrue(md.contains("[Docs](https://example.test/a)"), md);
        assertTrue(md.contains("<Main.Setup>") || md.contains("[Main.Setup](Main.Setup)"), md);
        assertTrue(md.contains("![logo.png](logo.png)"), md);
    }

    @Test
    public void macrosKeepTheirMeaning() throws Exception {
        String md = markdown("{{warning title=\"Careful\"}}Do **not** delete.{{/warning}}\n\n"
                + "{{code language=\"java\"}}\nint a = 1 < 2 ? 1 : 0;\n{{/code}}\n\n"
                + "{{plantuml}}\nAlice -> Bob: hi\n{{/plantuml}}");
        assertTrue(md.contains("> **Warning:** **Careful**"), md);
        assertTrue(md.contains("> Do **not** delete."), md);
        assertTrue(md.contains("```java\nint a = 1 < 2 ? 1 : 0;\n```"), md);
        assertTrue(md.contains("```plantuml\n@startuml\nAlice -> Bob: hi\n@enduml\n```"), md);
        assertFalse(md.contains("<span"), md);
    }

    @Test
    public void textModeDoesNotDrawDiagrams() throws Exception {
        String html = XWikiRendering.toTextXhtml("{{plantuml}}\nA -> B\n{{/plantuml}}", "xwiki/2.1");
        assertTrue(html.contains("plantuml-source"), html);
        assertFalse(html.contains("<img"), html);
        assertFalse(XWikiRendering.textMode(), "text mode ends with the call");
    }
}
