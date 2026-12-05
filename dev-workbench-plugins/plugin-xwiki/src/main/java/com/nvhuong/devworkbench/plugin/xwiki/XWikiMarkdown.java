package com.nvhuong.devworkbench.plugin.xwiki;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns the XHTML produced by XWiki Rendering into Markdown, the easiest form for AI clients to read: headings,
 * paragraphs, lists, tables, links, images, code blocks (with their language), message boxes as quotes and PlantUML
 * diagrams as their source.
 */
final class XWikiMarkdown {

    private XWikiMarkdown() {
    }

    /** Markdown for an XHTML fragment (several top-level elements are allowed). */
    static String fromXhtml(String fragment) {
        Element root = XWikiXml.parse("<div>" + XWikiHtml.xmlSafe(fragment) + "</div>").getDocumentElement();
        StringBuilder out = new StringBuilder();
        blocks(root, out);
        return tidy(out.toString());
    }

    private static void blocks(Node parent, StringBuilder out) {
        StringBuilder inline = new StringBuilder();
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element element && isBlock(element)) {
                flushInline(inline, out);
                block(element, out);
            } else {
                inline.append(inline(child));
            }
        }
        flushInline(inline, out);
    }

    private static void flushInline(StringBuilder inline, StringBuilder out) {
        String text = inline.toString().strip();
        if (!text.isEmpty()) out.append(text).append("\n\n");
        inline.setLength(0);
    }

    private static void block(Element element, StringBuilder out) {
        String tag = name(element);
        String css = " " + element.getAttribute("class") + " ";
        switch (tag) {
            case "h1", "h2", "h3", "h4", "h5", "h6" -> out.append("#".repeat(tag.charAt(1) - '0')).append(' ')
                    .append(inlineChildren(element).strip()).append("\n\n");
            case "p" -> {
                String text = inlineChildren(element).strip();
                if (!text.isEmpty()) out.append(text).append("\n\n");
            }
            case "ul", "ol" -> {
                list(element, out, "");
                out.append('\n');
            }
            case "dl" -> definitions(element, out);
            case "table" -> table(element, out);
            case "blockquote" -> quote(element, out, "");
            case "hr" -> out.append("---\n\n");
            case "pre" -> fence(element.getTextContent(), css.contains(" plantuml-source ") ? "plantuml" : "", out);
            default -> {
                if (css.contains(" xwikirenderingerrordescription ") || css.contains(" wikimodel-emptyline ")) return;
                if (css.contains(" code ")) {
                    fence(element.getTextContent(), element.getAttribute("data-language"), out);
                } else if (css.contains(" xwikirenderingerror ")) {
                    out.append("> **Error:** ").append(element.getTextContent().strip()).append("\n\n");
                } else if (messageLabel(css) != null) {
                    quote(element, out, "**" + messageLabel(css) + ":** ");
                } else if (css.contains(" box-title ")) {
                    out.append("**").append(inlineChildren(element).strip()).append("**\n\n");
                } else {
                    blocks(element, out);
                }
            }
        }
    }

    private static String messageLabel(String css) {
        if (css.contains(" infomessage ")) return "Info";
        if (css.contains(" warningmessage ")) return "Warning";
        if (css.contains(" errormessage ")) return "Error";
        if (css.contains(" successmessage ")) return "Success";
        return null;
    }

    /** Renders the children as Markdown and prefixes every line with "> ". */
    private static void quote(Element element, StringBuilder out, String lead) {
        StringBuilder inner = new StringBuilder();
        blocks(element, inner);
        String text = tidy(inner.toString()).strip();
        if (text.isEmpty()) return;
        for (String line : (lead + text).split("\n", -1)) {
            out.append(line.isEmpty() ? ">" : "> " + line).append('\n');
        }
        out.append('\n');
    }

    private static void list(Element list, StringBuilder out, String indent) {
        boolean ordered = name(list).equals("ol");
        int number = 1;
        for (Node child = list.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element item) || !name(item).equals("li")) continue;
            String marker = ordered ? (number++) + ". " : "- ";
            StringBuilder text = new StringBuilder();
            List<Element> nested = new ArrayList<>();
            for (Node part = item.getFirstChild(); part != null; part = part.getNextSibling()) {
                if (part instanceof Element element && (name(element).equals("ul") || name(element).equals("ol"))) {
                    nested.add(element);
                } else {
                    text.append(inline(part));
                }
            }
            out.append(indent).append(marker).append(text.toString().strip()).append('\n');
            for (Element sub : nested) list(sub, out, indent + " ".repeat(marker.length()));
        }
    }

    private static void definitions(Element list, StringBuilder out) {
        for (Node child = list.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element element)) continue;
            String text = inlineChildren(element).strip();
            if (name(element).equals("dt")) out.append("**").append(text).append("**\n");
            else if (name(element).equals("dd")) out.append(": ").append(text).append('\n');
        }
        out.append('\n');
    }

    private static void table(Element table, StringBuilder out) {
        List<List<String>> rows = new ArrayList<>();
        boolean header = false;
        for (Element row : descendants(table, "tr")) {
            List<String> cells = new ArrayList<>();
            for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNextSibling()) {
                if (!(cell instanceof Element element)) continue;
                String tag = name(element);
                if (!tag.equals("td") && !tag.equals("th")) continue;
                if (rows.isEmpty() && tag.equals("th")) header = true;
                cells.add(inlineChildren(element).strip().replace("|", "\\|").replace("\n", "<br>"));
            }
            if (!cells.isEmpty()) rows.add(cells);
        }
        if (rows.isEmpty()) return;
        int columns = rows.stream().mapToInt(List::size).max().orElse(1);
        List<String> first = header ? rows.remove(0) : java.util.Collections.nCopies(columns, "");
        out.append(row(first, columns)).append('|').append(" --- |".repeat(columns)).append('\n');
        for (List<String> row : rows) out.append(row(row, columns));
        out.append('\n');
    }

    private static String row(List<String> cells, int columns) {
        StringBuilder line = new StringBuilder("|");
        for (int i = 0; i < columns; i++) line.append(' ').append(i < cells.size() ? cells.get(i) : "").append(" |");
        return line.append('\n').toString();
    }

    private static void fence(String code, String language, StringBuilder out) {
        String text = code == null ? "" : code.replaceAll("^\\n+|\\s+$", "");
        String fence = text.contains("```") ? "~~~~" : "```";
        out.append(fence).append(language == null ? "" : language.trim()).append('\n')
                .append(text).append('\n').append(fence).append("\n\n");
    }

    private static String inlineChildren(Node parent) {
        StringBuilder text = new StringBuilder();
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            text.append(inline(child));
        }
        return text.toString();
    }

    private static String inline(Node node) {
        if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) {
            return node.getNodeValue().replace('\u00a0', ' ').replaceAll("\\s+", " ");
        }
        if (!(node instanceof Element element)) return "";
        String inner = inlineChildren(element);
        return switch (name(element)) {
            case "strong", "b" -> wrap(inner, "**");
            case "em", "i" -> wrap(inner, "*");
            case "del", "s", "strike" -> wrap(inner, "~~");
            case "tt", "code", "kbd" -> code(element.getTextContent());
            case "br" -> "  \n";
            case "a" -> link(element, inner);
            case "img" -> image(element);
            case "pre" -> code(element.getTextContent());
            case "script", "style" -> "";
            default -> inner;
        };
    }

    private static String link(Element element, String text) {
        String href = element.getAttribute("href");
        String label = text.strip();
        if (href.isEmpty()) return label;
        if (label.isEmpty() || label.equals(href)) return "<" + href + ">";
        return "[" + label + "](" + href + ")";
    }

    private static String image(Element element) {
        String src = element.getAttribute("src");
        if (src.isEmpty() || src.startsWith("icon:") || src.contains("xwiki-icons-")) return "";
        return "![" + element.getAttribute("alt") + "](" + src + ")";
    }

    private static String wrap(String text, String mark) {
        String trimmed = text.strip();
        if (trimmed.isEmpty()) return text;
        String lead = text.startsWith(" ") ? " " : "";
        String tail = text.endsWith(" ") ? " " : "";
        return lead + mark + trimmed + mark + tail;
    }

    private static String code(String text) {
        String value = text == null ? "" : text.replace('\u00a0', ' ');
        String tick = value.contains("`") ? "``" : "`";
        return tick + value + tick;
    }

    private static boolean isBlock(Element element) {
        return switch (name(element)) {
            case "h1", "h2", "h3", "h4", "h5", "h6", "p", "ul", "ol", "dl", "table", "blockquote", "hr", "pre",
                 "div" -> true;
            default -> false;
        };
    }

    private static List<Element> descendants(Element parent, String tag) {
        List<Element> found = new ArrayList<>();
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element element)) continue;
            if (name(element).equals(tag)) found.add(element);
            else if (!name(element).equals("table")) found.addAll(descendants(element, tag));
        }
        return found;
    }

    private static String name(Element element) {
        String local = element.getLocalName() == null ? element.getTagName() : element.getLocalName();
        return local.toLowerCase(Locale.ROOT);
    }

    /** At most one blank line between blocks, no trailing spaces at the end. */
    private static String tidy(String markdown) {
        return markdown.replaceAll("\\n{3,}", "\n\n").strip() + "\n";
    }
}
