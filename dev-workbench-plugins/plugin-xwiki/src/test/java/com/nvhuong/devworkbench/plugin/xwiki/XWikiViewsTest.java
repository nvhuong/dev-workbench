package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;

public class XWikiViewsTest {

    @Test
    public void everyKindOfFileGetsAComponent() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-views");
        Files.writeString(folder.resolve("Home.xwiki"), "= Home =\n\n[[image:logo.png]]");
        BufferedImage picture = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(picture, "png", folder.resolve("logo.png").toFile());
        Files.writeString(folder.resolve("notes.txt"), "plain text");
        Files.write(folder.resolve("manual.pdf"), new byte[]{'%', 'P', 'D', 'F'});
        Files.write(folder.resolve("archive.zip"), new byte[]{1, 2, 3});

        XWikiViews.Shown page = XWikiViews.load(folder.resolve("Home.xwiki"));
        assertEquals(page.kind(), XWikiFiles.Kind.PAGE);
        assertNotNull(XWikiViews.component(page, link -> { }));

        XWikiViews.Shown image = XWikiViews.load(folder.resolve("logo.png"));
        assertEquals(image.kind(), XWikiFiles.Kind.IMAGE);
        assertNotNull(image.image());
        assertNotNull(XWikiViews.component(image, link -> { }));

        XWikiViews.Shown text = XWikiViews.load(folder.resolve("notes.txt"));
        assertEquals(text.kind(), XWikiFiles.Kind.TEXT);
        assertEquals(text.text(), "plain text");
        assertNotNull(XWikiViews.component(text, link -> { }));

        XWikiViews.Shown pdf = XWikiViews.load(folder.resolve("manual.pdf"));
        assertEquals(pdf.kind(), XWikiFiles.Kind.PDF);
        assertNull(pdf.text());
        assertNotNull(XWikiViews.component(pdf, link -> { }));

        XWikiViews.Shown archive = XWikiViews.load(folder.resolve("archive.zip"));
        assertEquals(archive.kind(), XWikiFiles.Kind.BINARY);
        assertNotNull(XWikiViews.component(archive, link -> { }));
    }

    @Test
    public void svgIsDrawnWithBatik() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-svg");
        Files.writeString(folder.resolve("diagram.svg"), "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"40\" "
                + "height=\"20\"><rect width=\"40\" height=\"20\" fill=\"#34b36b\"/></svg>");

        XWikiViews.Shown shown = XWikiViews.load(folder.resolve("diagram.svg"));

        assertEquals(shown.kind(), XWikiFiles.Kind.IMAGE);
        assertEquals(shown.image().getWidth(), 40);
        assertNotNull(XWikiViews.component(shown, link -> { }));
    }

    @Test
    public void brokenSvgFallsBackToAnExternalFile() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-svg-broken");
        Files.writeString(folder.resolve("broken.svg"), "not an svg");

        XWikiViews.Shown shown = XWikiViews.load(folder.resolve("broken.svg"));

        assertEquals(shown.kind(), XWikiFiles.Kind.BINARY);
        assertNotNull(XWikiViews.component(shown, link -> { }));
    }

    @Test
    public void panelStartsWithoutAFolder() {
        assertNotNull(new XWikiPanel(null));
    }

    @Test
    public void listShowsOtherFilesInGray() {
        javax.swing.JList<Path> list = new javax.swing.JList<>();
        XWikiPanel.FileCellRenderer renderer = new XWikiPanel.FileCellRenderer();
        java.awt.Color page = renderer.getListCellRendererComponent(list, Path.of("Home.xwiki"), 0, false, false)
                .getForeground();
        java.awt.Color other = renderer.getListCellRendererComponent(list, Path.of("logo.png"), 1, false, false)
                .getForeground();
        java.awt.Color selected = renderer.getListCellRendererComponent(list, Path.of("logo.png"), 1, true, false)
                .getForeground();
        assertEquals(page, list.getForeground());
        org.testng.Assert.assertNotEquals(other, page);
        assertEquals(selected, list.getSelectionForeground(), "a selected file keeps the selection colors");
    }
}
