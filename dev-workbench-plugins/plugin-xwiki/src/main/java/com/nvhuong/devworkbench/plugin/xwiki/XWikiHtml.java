package com.nvhuong.devworkbench.plugin.xwiki;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Wraps rendered XHTML in a page that looks like the XWiki Flamingo skin with its default Iceberg color theme:
 * same fonts, colors, headings, tables, message boxes and code boxes. The CSS only uses what both Flying Saucer and
 * browsers understand, so the same document is used in the viewer and when the page is opened in a browser.
 */
final class XWikiHtml {

    static final String CSS = """
            html { background-color: #ffffff; }
            body { margin: 0; padding: 18px 28px 28px 28px; background-color: #ffffff; color: #222222;
                   font-family: "Open Sans", "Helvetica Neue", Helvetica, Arial, sans-serif;
                   font-size: 14px; line-height: 1.42857; }
            #document-title { border-bottom: 1px solid #e8e8e8; margin: 0 0 20px 0; padding-bottom: 8px; }
            #document-title h1 { margin: 6px 0 4px 0; font-size: 30px; }
            #document-path { color: #727272; font-size: 12px; }
            h1, h2, h3, h4, h5, h6 { font-family: inherit; font-weight: 500; line-height: 1.1; color: inherit; }
            h1, h2, h3 { margin-top: 20px; margin-bottom: 10px; }
            h4, h5, h6 { margin-top: 10px; margin-bottom: 10px; }
            h1 { font-size: 36px; } h2 { font-size: 30px; } h3 { font-size: 24px; }
            h4 { font-size: 18px; } h5 { font-size: 14px; } h6 { font-size: 12px; }
            p { margin: 0 0 10px 0; }
            a { color: #2f6faf; text-decoration: underline; }
            ul.wikitoc a, #document-path a { text-decoration: none; }
            ul, ol { margin-top: 0; margin-bottom: 10px; }
            ul ul, ul ol, ol ul, ol ol { margin-bottom: 0; }
            dl { margin-top: 0; margin-bottom: 20px; }
            dt { font-weight: bold; line-height: 1.42857; }
            dd { margin-left: 0; line-height: 1.42857; }
            strong, b { font-weight: bold; }
            hr { margin-top: 20px; margin-bottom: 20px; border: 0; border-top: 1px solid #eeeeee; height: 0; }
            blockquote { padding: 10px 20px; margin: 0 0 20px 0; font-size: 17.5px; border-left: 5px solid #eeeeee; }
            blockquote p { margin: 0; }
            table { border-collapse: collapse; border-spacing: 0; width: 100%; margin-bottom: 20px;
                    background-color: transparent; }
            th, td { padding: 8px; line-height: 1.42857; vertical-align: top; text-align: left;
                     border-top: 1px solid #dddddd; }
            th { font-weight: bold; border-bottom: 2px solid #dddddd; }
            img { border: 0; vertical-align: middle; }
            .plantuml { margin: 0 0 10px 0; }
            .plantuml img { max-width: 100%; }
            tt, code, kbd, pre, .code { font-family: Menlo, Monaco, Consolas, "Courier New", monospace; }
            code { padding: 2px 4px; font-size: 90%; color: #c7254e; background-color: #f9f2f4; }
            tt { font-size: 95%; }
            pre { margin: 0 0 10px 0; white-space: pre; }
            .wikimodel-emptyline { height: 1em; }
            .hidden { display: none; }
            .box { min-height: 20px; padding: 19px; margin-bottom: 20px; background-color: #fafafa;
                   border: 1px solid #e8e8e8; border-radius: 4px; overflow: auto; }
            .box > .box-title, .box > div > .box-title { font-weight: bold; margin-bottom: 4px; }
            .box > div > p:last-child, .box > p:last-child { margin-bottom: 0; }
            .code { white-space: pre-wrap; word-wrap: break-word; font-size: 13px; line-height: 1.42857;
                    color: #222222; }
            code.code { white-space: normal; color: #222222; background-color: #f5f5f5; }
            .code-keyword { color: #008000; font-weight: bold; }
            .code-string { color: #ba2121; }
            .code-comment { color: #3d7b7b; font-style: italic; }
            .code-number { color: #666666; }
            .code-annotation { color: #aa22ff; }
            .code-attribute { color: #687822; }
            div.infomessage, div.warningmessage, div.errormessage, div.successmessage {
                   padding: 20px; border: 0; border-left: 4px solid; border-radius: 4px; }
            div.infomessage > img, div.warningmessage > img, div.errormessage > img, div.successmessage > img {
                   float: left; width: 16px; height: 16px; margin: 1px 14px 0 0; }
            div.infomessage > img + div, div.warningmessage > img + div, div.errormessage > img + div,
            div.successmessage > img + div { margin-left: 30px; }
            .infomessage { color: #31708f; background-color: #e1f1f9; border-color: #337ab7; }
            .warningmessage { color: #8a6d3b; background-color: #fcf8e3; border-color: #f0ad4e; }
            .errormessage { color: #a94442; background-color: #f8ecec; border-color: #ca302c; }
            .successmessage { color: #3c763d; background-color: #e5f3df; border-color: #077537; }
            span.infomessage, span.warningmessage, span.errormessage, span.successmessage { padding: 0 2px; }
            .plainmessage { color: #727272; }
            div.xwikirenderingerror { color: #a94442; background-color: #f8ecec; border: 1px solid #ebccd1;
                   border-radius: 4px; padding: 15px 19px; margin-bottom: 20px; }
            span.xwikirenderingerror { color: #a94442; background-color: #f8ecec; }
            .xwiki-viewer-script { color: #727272; font-style: italic; }
            .footnotes { font-size: 12px; color: #727272; }
            """;

    private static final Pattern NAMED_ENTITY = Pattern.compile("&(nbsp|copy|reg|trade|hellip|mdash|ndash|laquo|raquo|"
            + "lsquo|rsquo|ldquo|rdquo|bull|middot|times|euro|deg|para|sect|shy|zwj|zwnj);");

    private static volatile Path iconFolder;

    private XWikiHtml() {
    }

    /** A complete XHTML page: XWiki-like title header followed by the rendered content. */
    static String page(String title, String subtitle, String bodyXhtml) {
        StringBuilder html = new StringBuilder(bodyXhtml.length() + CSS.length() + 512);
        html.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<html xmlns=\"http://www.w3.org/1999/xhtml\"><head>")
                .append("<meta http-equiv=\"Content-Type\" content=\"text/html; charset=UTF-8\"/>")
                .append("<title>").append(escape(title)).append("</title>")
                .append("<style type=\"text/css\">").append(CSS).append("</style></head><body>");
        if (title != null && !title.isBlank()) {
            html.append("<div id=\"document-title\">");
            if (subtitle != null && !subtitle.isBlank()) {
                html.append("<div id=\"document-path\">").append(escape(subtitle)).append("</div>");
            }
            html.append("<h1>").append(escape(title)).append("</h1></div>");
        }
        html.append("<div id=\"xwikicontent\">").append(xmlSafe(withIcons(bodyXhtml))).append("</div>");
        html.append("</body></html>");
        return html.toString();
    }

    /** The page rendered by XWiki Rendering, or its source with a note when it cannot be rendered. */
    static String renderPage(XWikiFiles.Page page) {
        return renderPage(page, XWikiRendering.Mode.SCREEN);
    }

    /** The page for PDF: like {@link #renderPage(XWikiFiles.Page)} with diagrams drawn as SVG. */
    static String renderPrintPage(XWikiFiles.Page page) {
        return renderPage(page, XWikiRendering.Mode.PRINT);
    }

    private static String renderPage(XWikiFiles.Page page, XWikiRendering.Mode mode) {
        String location = page.location().isBlank() ? "" : String.join(" / ", page.location().split("\\."));
        if (!page.syntax().isBlank() && !XWikiRendering.canParse(page.syntax())) {
            return sourcePage(page.title(), XWikiI18n.t("not_xwiki", page.syntax()), page.source());
        }
        try {
            return page(page.title(), location, XWikiRendering.toXhtml(page.source(), page.syntax(), mode));
        } catch (Exception | LinkageError failure) {
            return sourcePage(page.title(), XWikiI18n.t("render_failed", String.valueOf(failure.getMessage())),
                    page.source());
        }
    }

    /** A page with a single message, styled like the wiki. */
    static String message(String text) {
        return page("", "", "<div class=\"box plainmessage\"><p>" + escape(text) + "</p></div>");
    }

    /** Source shown as code when its syntax cannot be rendered. */
    static String sourcePage(String title, String note, String source) {
        return page(title, "", "<div class=\"box warningmessage\"><div><p>" + escape(note) + "</p></div></div>"
                + "<div class=\"box\"><div class=\"code\">" + escape(source) + "</div></div>");
    }

    static String escape(String text) {
        return XWikiCodeHighlighter.escape(text == null ? "" : text);
    }

    /** Named HTML entities are not defined in XML; they are turned into numeric references. */
    static String xmlSafe(String xhtml) {
        Matcher matcher = NAMED_ENTITY.matcher(xhtml);
        StringBuilder out = new StringBuilder(xhtml.length());
        while (matcher.find()) {
            matcher.appendReplacement(out, "&#" + entityCode(matcher.group(1)) + ";");
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static int entityCode(String name) {
        return switch (name) {
            case "nbsp" -> 160;
            case "copy" -> 169;
            case "reg" -> 174;
            case "trade" -> 8482;
            case "hellip" -> 8230;
            case "mdash" -> 8212;
            case "ndash" -> 8211;
            case "laquo" -> 171;
            case "raquo" -> 187;
            case "lsquo" -> 8216;
            case "rsquo" -> 8217;
            case "ldquo" -> 8220;
            case "rdquo" -> 8221;
            case "bull" -> 8226;
            case "middot" -> 183;
            case "times" -> 215;
            case "euro" -> 8364;
            case "deg" -> 176;
            case "para" -> 182;
            case "sect" -> 167;
            case "shy" -> 173;
            case "zwj" -> 8205;
            default -> 8204;
        };
    }

    /**
     * Message macros reference wiki icons as {@code icon:information}, which only the wiki can serve. They are
     * replaced by small images drawn once into a temporary folder.
     */
    static String withIcons(String xhtml) {
        if (!xhtml.contains("src=\"icon:")) return xhtml;
        Matcher matcher = Pattern.compile("src=\"icon:([A-Za-z0-9_-]+)\"").matcher(xhtml);
        StringBuilder out = new StringBuilder(xhtml.length());
        while (matcher.find()) {
            Path icon = icon(matcher.group(1));
            matcher.appendReplacement(out, Matcher.quoteReplacement("src=\"" + icon.toUri() + "\""));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    static Path icon(String name) {
        String kind = iconKind(name);
        try {
            Path folder = iconFolder;
            if (folder == null) {
                synchronized (XWikiHtml.class) {
                    folder = iconFolder;
                    if (folder == null) {
                        folder = Files.createTempDirectory("xwiki-icons-");
                        folder.toFile().deleteOnExit();
                        iconFolder = folder;
                    }
                }
            }
            Path file = folder.resolve(kind + ".png");
            if (!Files.exists(file)) {
                ImageIO.write(drawIcon(kind), "png", file.toFile());
                file.toFile().deleteOnExit();
            }
            return file;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** Maps XWiki icon names (Silk and Font Awesome) to the four message kinds. */
    static String iconKind(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("accept") || lower.contains("tick") || lower.contains("check") || lower.contains("success")) {
            return "success";
        }
        if (lower.equals("error") || lower.contains("warn")) return "warning";
        if (lower.contains("cross") || lower.contains("exclamation") || lower.contains("cancel")) return "error";
        return "info";
    }

    private static BufferedImage drawIcon(String kind) {
        int size = 16;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        switch (kind) {
            case "warning" -> {
                Path2D triangle = new Path2D.Double();
                triangle.moveTo(8, 1);
                triangle.lineTo(15.5, 14.5);
                triangle.lineTo(0.5, 14.5);
                triangle.closePath();
                g.setColor(new Color(0xf0ad4e));
                g.fill(triangle);
                g.setColor(Color.WHITE);
                g.fillRect(7, 5, 2, 5);
                g.fillRect(7, 11, 2, 2);
            }
            case "error" -> {
                g.setColor(new Color(0xca302c));
                g.fillOval(0, 0, size, size);
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(5, 5, 11, 11);
                g.drawLine(11, 5, 5, 11);
            }
            case "success" -> {
                g.setColor(new Color(0x077537));
                g.fillOval(0, 0, size, size);
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawPolyline(new int[]{4, 7, 12}, new int[]{8, 11, 5}, 3);
            }
            default -> {
                g.setColor(new Color(0x337ab7));
                g.fillOval(0, 0, size, size);
                g.setColor(Color.WHITE);
                g.fillRect(7, 7, 2, 6);
                g.fillOval(7, 3, 2, 2);
            }
        }
        g.dispose();
        return image;
    }
}
