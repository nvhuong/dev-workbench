package com.nvhuong.devworkbench.plugin.xwiki;

import com.openhtmltopdf.extend.FSSupplier;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.svgsupport.BatikSVGDrawer;
import org.w3c.dom.Document;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Saves a rendered page as PDF with openhtmltopdf (shipped with the application). The page keeps the wiki styles;
 * A4 pages get page numbers, Open Sans and JetBrains Mono are embedded so Vietnamese text prints correctly, and
 * PlantUML diagrams rendered in print mode are drawn as vector SVG.
 */
final class XWikiPdf {

    static final String PRINT_CSS = """
            @page { size: A4; margin: 16mm 14mm 18mm 14mm;
                    @bottom-right { content: counter(page) " / " counter(pages); font-family: "Open Sans";
                                    font-size: 9px; color: #727272; } }
            html, body { background-color: #ffffff; }
            body { padding: 0; font-family: "Open Sans", "Droid Sans Fallback", sans-serif; font-size: 12px; }
            tt, code, kbd, pre, .code { font-family: "JetBrains Mono", "Droid Sans Fallback", monospace; }
            .code { font-size: 10px; }
            img { max-width: 100%; page-break-inside: avoid; }
            h1, h2, h3, h4, h5, h6, .box-title { page-break-after: avoid; }
            tr, .infomessage, .warningmessage, .errormessage, .successmessage, .plantuml { page-break-inside: avoid; }
            .xwikirenderingerrordescription { display: none; }
            """;

    private static final String FONTS = "/xwiki-fonts/";

    private XWikiPdf() {
    }

    /** Writes the page as PDF to {@code target}, replacing it only once the whole document is written. */
    static void write(String pageHtml, Path baseDir, Path target) throws IOException {
        Path absolute = target.toAbsolutePath().normalize();
        Files.createDirectories(absolute.getParent());
        Document document = XWikiXml.parse(printable(pageHtml));
        String base = baseDir == null ? absolute.getParent().toUri().toString() : baseDir.toUri().toString();
        // Created like any new file (not with createTempFile, which makes it private to the owner).
        Path temporary = absolute.resolveSibling("." + absolute.getFileName() + "." + System.nanoTime() + ".part");
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(XWikiPdf.class.getClassLoader());
        try (OutputStream output = Files.newOutputStream(temporary, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withW3cDocument(document, base);
            builder.useSVGDrawer(new BatikSVGDrawer());
            font(builder, "OpenSans-Regular.ttf", "Open Sans", 400, FontStyle.NORMAL);
            font(builder, "OpenSans-Bold.ttf", "Open Sans", 700, FontStyle.NORMAL);
            font(builder, "OpenSans-Italic.ttf", "Open Sans", 400, FontStyle.ITALIC);
            font(builder, "OpenSans-BoldItalic.ttf", "Open Sans", 700, FontStyle.ITALIC);
            font(builder, "JetBrainsMono-Regular.ttf", "JetBrains Mono", 400, FontStyle.NORMAL);
            font(builder, "JetBrainsMono-Bold.ttf", "JetBrains Mono", 700, FontStyle.NORMAL);
            font(builder, "JetBrainsMono-Italic.ttf", "JetBrains Mono", 400, FontStyle.ITALIC);
            font(builder, "JetBrainsMono-BoldItalic.ttf", "JetBrains Mono", 700, FontStyle.ITALIC);
            if (XWikiPdf.class.getResource("/fonts/DroidSansFallback.ttf") != null) {
                // CJK fallback shipped with the application
                builder.useFont((FSSupplier<InputStream>) () -> XWikiPdf.class.getResourceAsStream(
                        "/fonts/DroidSansFallback.ttf"), "Droid Sans Fallback");
            }
            builder.withProducer("DevWorkbench XWiki viewer");
            builder.toStream(output);
            builder.run();
        } catch (IOException | RuntimeException | LinkageError failure) {
            Files.deleteIfExists(temporary);
            throw failure instanceof IOException io ? io : new IOException("PDF export failed: " + failure.getMessage(), failure);
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
        try {
            Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException notAtomic) {
            Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** The page with the print style sheet added after the screen styles. */
    static String printable(String pageHtml) {
        int end = pageHtml.indexOf("</style>");
        if (end < 0) return pageHtml.replaceFirst("<head>", "<head><style type=\"text/css\">" + PRINT_CSS + "</style>");
        return pageHtml.substring(0, end) + PRINT_CSS + pageHtml.substring(end);
    }

    /** A file in {@code folder} named after the title that does not exist yet: "Title.pdf", "Title (2).pdf"... */
    static Path newFile(Path folder, String title) {
        String name = XWikiExport.fileName(title);
        Path file = XWikiExport.resolve(folder, name + ".pdf");
        for (int i = 2; Files.exists(file); i++) file = XWikiExport.resolve(folder, name + " (" + i + ").pdf");
        return file;
    }

    private static void font(PdfRendererBuilder builder, String file, String family, int weight, FontStyle style) {
        builder.useFont((FSSupplier<InputStream>) () -> {
            InputStream input = XWikiPdf.class.getResourceAsStream(FONTS + file);
            if (input == null) throw new IllegalStateException("missing font " + file);
            return input;
        }, family, weight, style, true);
    }
}
