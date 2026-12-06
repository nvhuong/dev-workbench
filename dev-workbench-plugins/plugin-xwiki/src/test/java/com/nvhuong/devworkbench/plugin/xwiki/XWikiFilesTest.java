package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class XWikiFilesTest {

    @Test
    public void listsEveryVisibleFileAndSkipsHiddenOnes() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-list");
        Files.createDirectories(folder.resolve("images"));
        Files.createDirectories(folder.resolve(".git"));
        Files.writeString(folder.resolve("Home.xwiki"), "= Home =");
        Files.write(folder.resolve("images/logo.png"), new byte[]{1, 2, 3});
        Files.write(folder.resolve("manual.pdf"), new byte[]{1, 2, 3});
        Files.writeString(folder.resolve(".DS_Store"), "x");
        Files.writeString(folder.resolve(".git/HEAD"), "ref");

        List<Path> files = XWikiFiles.listFiles(folder);

        assertEquals(files, List.of(Path.of("Home.xwiki"), Path.of("images/logo.png"), Path.of("manual.pdf")));
    }

    @Test
    public void kindFollowsExtensionAndXWikiContent() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-kind");
        Path export = Files.writeString(folder.resolve("Sample.xml"), "<xwikidoc><title>T</title></xwikidoc>");
        Path plain = Files.writeString(folder.resolve("data.xml"), "<root/>");

        assertEquals(XWikiFiles.kindOf(folder.resolve("Setup.wiki")), XWikiFiles.Kind.PAGE);
        assertEquals(XWikiFiles.kindOf(export), XWikiFiles.Kind.PAGE);
        assertEquals(XWikiFiles.kindOf(plain), XWikiFiles.Kind.TEXT);
        assertEquals(XWikiFiles.kindOf(folder.resolve("photo.JPG")), XWikiFiles.Kind.IMAGE);
        assertEquals(XWikiFiles.kindOf(folder.resolve("manual.pdf")), XWikiFiles.Kind.PDF);
        assertEquals(XWikiFiles.kindOf(folder.resolve("archive.zip")), XWikiFiles.Kind.BINARY);
    }

    @Test
    public void xmlExportAttachmentsAreWrittenNextToThePage() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-attachments");
        byte[] image = {(byte) 0x89, 'P', 'N', 'G'};
        String encoded = Base64.getEncoder().encodeToString(image);
        String xml = "<xwikidoc><web>Main.Docs</web><title>Setup</title><syntaxId>xwiki/2.1</syntaxId>"
                + "<content>[[image:logo.png]]</content>"
                + "<attachment><filename>logo.png</filename><content>" + encoded + "</content></attachment>"
                + "</xwikidoc>";
        Path file = Files.writeString(folder.resolve("Setup.xml"), xml);

        XWikiFiles.Page page = XWikiFiles.read(file);

        assertEquals(page.title(), "Setup");
        assertEquals(page.location(), "Main.Docs");
        assertEquals(page.source(), "[[image:logo.png]]");
        assertEquals(page.attachments().size(), 1);
        Path attachment = page.attachments().get(0);
        assertEquals(attachment.getFileName().toString(), "logo.png");
        assertEquals(Files.readAllBytes(attachment), image);
        assertEquals(page.directory(), attachment.getParent());
        assertFalse(attachment.startsWith(folder), "attachments live in their own temporary folder");
    }

    @Test
    public void attachmentNamesCannotEscapeTheirFolder() {
        assertEquals(XWikiFiles.safeName("../../etc/passwd", 1), "passwd");
        assertEquals(XWikiFiles.safeName("C:\\temp\\a.png", 2), "a.png");
        assertEquals(XWikiFiles.safeName("..", 3), "attachment-3");
        assertEquals(XWikiFiles.safeName(null, 4), "attachment-4");
        assertTrue(XWikiFiles.safeName("photo.png", 5).equals("photo.png"));
    }

    @Test
    public void unreadableXmlAttachmentIsSkippedNotFatal() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-bad-attachment");
        String xml = "<xwikidoc><title>T</title><content>text</content>"
                + "<attachment><filename>broken.bin</filename><content>%%%not-base64%%%</content></attachment>"
                + "</xwikidoc>";
        Path file = Files.writeString(folder.resolve("T.xml"), xml, StandardCharsets.UTF_8);

        XWikiFiles.Page page = XWikiFiles.read(file);

        assertEquals(page.source(), "text");
        assertEquals(page.title(), "T");
    }

    @Test
    public void wikiReferencesFindPagesOfTheFolder() {
        List<Path> files = List.of(Path.of("Home.xwiki"), Path.of("Main/Setup.xml"), Path.of("Docs/Guide/WebHome.xml"),
                Path.of("other/Setup.wiki"), Path.of("images/Setup.png"));
        assertEquals(XWikiFiles.findPage(files, "Main.Setup"), java.util.Optional.of(Path.of("Main/Setup.xml")));
        assertEquals(XWikiFiles.findPage(files, "xwiki:Main.Setup"), java.util.Optional.of(Path.of("Main/Setup.xml")));
        assertEquals(XWikiFiles.findPage(files, "Docs.Guide.WebHome"),
                java.util.Optional.of(Path.of("Docs/Guide/WebHome.xml")));
        assertEquals(XWikiFiles.findPage(files, "Home"), java.util.Optional.of(Path.of("Home.xwiki")));
        assertEquals(XWikiFiles.findPage(files, "Missing.Page"), java.util.Optional.empty());
    }

    @Test
    public void xwikiPagesComeFirstThenTheOtherFiles() {
        List<Path> sorted = List.of(Path.of("Guide.wiki"), Path.of("Home.xwiki"), Path.of("images/logo.png"),
                Path.of("manual.pdf"), Path.of("sub/Setup.XWIKI"), Path.of("xar/Sample.xml"));
        assertEquals(XWikiFiles.xwikiFirst(sorted), List.of(Path.of("Home.xwiki"), Path.of("sub/Setup.XWIKI"),
                Path.of("Guide.wiki"), Path.of("images/logo.png"), Path.of("manual.pdf"), Path.of("xar/Sample.xml")));
        assertTrue(XWikiFiles.isXWikiFile(Path.of("a/b.xwiki")));
        assertFalse(XWikiFiles.isXWikiFile(Path.of("b.wiki")));
    }
}
