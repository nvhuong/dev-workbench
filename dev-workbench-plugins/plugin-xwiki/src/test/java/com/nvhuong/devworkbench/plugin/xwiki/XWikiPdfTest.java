package com.nvhuong.devworkbench.plugin.xwiki;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class XWikiPdfTest {

    @Test
    public void vietnameseTextCodeAndDiagramsArePrinted() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-pdf");
        Path source = Files.writeString(folder.resolve("Guide.xwiki"), "= Cấu hình hệ thống =\n\n"
                + "Đây là **hướng dẫn** //chi tiết//.\n\n{{warning}}Kiểm tra OTP trước khi chạy.{{/warning}}\n\n"
                + "{{code language=\"java\"}}\n// Đọc cấu hình\nint retries = 3;\n{{/code}}\n\n"
                + "{{plantuml}}\nKhách -> App: Đăng nhập\n{{/plantuml}}");
        XWikiFiles.Page page = XWikiFiles.read(source);
        Path pdf = folder.resolve("out/Guide.pdf");

        XWikiPdf.write(XWikiHtml.renderPrintPage(page), page.directory(), pdf);

        try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
            assertTrue(document.getNumberOfPages() >= 1);
            String text = new PDFTextStripper().getText(document);
            assertTrue(text.contains("Cấu hình hệ thống"), text);
            assertTrue(text.contains("Kiểm tra OTP trước khi chạy."), text);
            assertTrue(text.contains("// Đọc cấu hình"), "italic code comment keeps its accents: " + text);
            assertTrue(text.contains("1 / 1"), "page numbers: " + text);
            assertTrue(fonts(document).stream().anyMatch(name -> name.contains("OpenSans")), fonts(document).toString());
            assertTrue(fonts(document).stream().anyMatch(name -> name.contains("JetBrainsMono")), fonts(document).toString());
        }
        try (var listing = Files.list(pdf.getParent())) {
            assertEquals(listing.count(), 1L, "no temporary file is left next to the PDF");
        }
    }

    @Test
    public void newFilesNeverReplaceExistingOnes() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-pdf-names");
        String name = XWikiPdf.newFile(folder, "Hướng dẫn: A/B").getFileName().toString();
        // Accents are dropped only where the file system encoding cannot store them.
        assertTrue(name.equals("Hướng dẫn- A-B.pdf") || name.equals("Huong dan- A-B.pdf"), name);
        assertEquals(XWikiExport.ascii("Cài đặt Đăng nhập"), "Cai dat Dang nhap");
        Files.writeString(folder.resolve("Home.pdf"), "x");
        Files.writeString(folder.resolve("Home (2).pdf"), "x");
        assertEquals(XWikiPdf.newFile(folder, "Home").getFileName().toString(), "Home (3).pdf");
    }

    @Test
    public void printStylesComeAfterTheScreenStyles() {
        String html = XWikiPdf.printable("<html><head><style>body { color: red; }</style></head><body/></html>");
        assertTrue(html.indexOf("color: red") < html.indexOf("@page"), html);
    }

    private static Set<String> fonts(PDDocument document) throws Exception {
        Set<String> names = new HashSet<>();
        for (PDPage page : document.getPages()) {
            for (COSName name : page.getResources().getFontNames()) {
                names.add(page.getResources().getFont(name).getName());
            }
        }
        return names;
    }
}
