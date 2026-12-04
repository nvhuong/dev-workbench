package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class XWikiPlantUmlTest {

    @Test
    public void sourceIsWrappedAndUsesSmetanaWithoutGraphviz() {
        assertEquals(XWikiPlantUml.source("A -> B", false), "@startuml\nA -> B\n@enduml");
        assertEquals(XWikiPlantUml.source("@startuml\nA -> B\n@enduml", true),
                "@startuml\n!pragma layout smetana\nA -> B\n@enduml");
        assertEquals(XWikiPlantUml.source("@startmindmap\n* a\n@endmindmap", false), "@startmindmap\n* a\n@endmindmap");
        String explicit = "@startuml\n!pragma layout elk\nA -> B\n@enduml";
        assertEquals(XWikiPlantUml.source(explicit, true), explicit);
    }

    @Test
    public void sequenceDiagramIsDrawnAndCached() throws Exception {
        Path first = XWikiPlantUml.png("Alice -> Bob: Xin chào\nBob --> Alice: OK");
        BufferedImage image = ImageIO.read(first.toFile());
        assertNotNull(image);
        assertTrue(image.getWidth() > 50 && image.getHeight() > 50, image.getWidth() + "x" + image.getHeight());
        assertEquals(XWikiPlantUml.png("Alice -> Bob: Xin chào\nBob --> Alice: OK"), first);
    }

    @Test
    public void classDiagramIsDrawnEvenWithoutGraphviz() throws Exception {
        Path image = XWikiPlantUml.png("class Order {\n  +id: long\n}\nclass Line\nOrder *-- Line", true);
        assertTrue(Files.size(image) > 0);
        BufferedImage drawn = ImageIO.read(image.toFile());
        assertNotNull(drawn);
        assertTrue(drawn.getHeight() > 100, "both classes are laid out: " + drawn.getWidth() + "x" + drawn.getHeight());
    }

    @Test
    public void macroInsertsTheDiagramImage() throws Exception {
        String html = XWikiRendering.toXhtml("{{plantuml}}\nA -> B: hi\n{{/plantuml}}", "xwiki/2.1");
        assertTrue(html.contains("<div class=\"plantuml\"><img src=\"file:"), html);
        assertFalse(html.contains("Unknown macro"), html);
    }
}
