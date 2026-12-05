package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class XWikiExportTest {

    @Test
    public void localImagesAreEmbeddedAndRemoteOnesKept() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-export");
        Files.write(folder.resolve("logo.png"), new byte[]{1, 2, 3});
        Path other = Files.createTempFile("diagram", ".png");
        Files.write(other, new byte[]{4, 5});
        String page = "<html><head><title>T</title></head><body><img src=\"logo.png\" alt=\"a\"/>"
                + "<img src=\"" + other.toUri() + "\"/><img src=\"https://example.test/x.png\"/>"
                + "<a href=\"manual.pdf\">pdf</a></body></html>";

        String html = XWikiExport.standalone(page, folder);

        assertTrue(html.contains("<img src=\"data:image/png;base64,AQID\" alt=\"a\"/>"), html);
        assertTrue(html.contains("<img src=\"data:image/png;base64,BAU=\"/>"), html);
        assertTrue(html.contains("<img src=\"https://example.test/x.png\"/>"), html);
        assertTrue(html.contains("<head><base href=\"" + folder.toUri() + "\"/>"), html);
    }

    @Test
    public void writesTheFileUnderASafeName() throws Exception {
        Path target = Files.createTempDirectory("xwiki-export-target");
        Path file = XWikiExport.write("<html><head></head><body>x</body></html>", null, "A/B & C: test?", target);
        assertEquals(file.getParent(), target);
        assertEquals(file.getFileName().toString(), "A-B - C- test.html");
        assertFalse(Files.readString(file).contains("<base"));
        assertEquals(XWikiExport.fileName("  "), "page");
        assertEquals(XWikiExport.fileName("Hướng dẫn cài đặt"), "Hướng dẫn cài đặt");
    }
}
