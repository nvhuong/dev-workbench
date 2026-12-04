package com.nvhuong.devworkbench.plugin.xwiki;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts XWiki 2.x syntax to HTML. It covers the markup used in ordinary pages: headings, emphasis, lists, tables,
 * links, images, code blocks, rules and the callout macros. Everything else is shown as escaped text, so page content
 * can never inject markup or scripts into the viewer.
 */
final class XWikiRenderer {
    static final Set<String> CODE_MACROS = Set.of("code", "noformat", "groovy", "java", "sql", "xml", "json", "velocity", "html");
    static final Set<String> CALLOUT_MACROS = Set.of("info", "warning", "error", "success", "note", "important", "box");
    private static final int MAX_DEPTH = 8;

    private static final Pattern HEADING = Pattern.compile("^(={1,6})(.+?)\\1$");
    private static final Pattern LIST_ITEM = Pattern.compile("^(\\*+|1\\.(?:1\\.)*)\\s+(.*)$");
    private static final Pattern MACRO_OPEN = Pattern.compile("^\\{\\{([a-zA-Z]+)(\\s[^}]*)?\\}\\}(.*)$");
    private static final Pattern MACRO_LINE = Pattern.compile("^\\{\\{/?[a-zA-Z]+[^}]*\\}\\}$");
    private static final Pattern LITERAL = Pattern.compile("\\{\\{\\{(.+?)\\}\\}\\}");
    private static final Pattern ESCAPED_CHAR = Pattern.compile("~(.)");
    private static final Pattern LINK = Pattern.compile("\\[\\[(.+?)\\]\\]");
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern ITALIC = Pattern.compile("//(.+?)//");
    private static final Pattern UNDERLINE = Pattern.compile("__(.+?)__");
    private static final Pattern STRIKE = Pattern.compile("--(.+?)--");
    private static final Pattern MONOSPACE = Pattern.compile("##(.+?)##");
    private static final Pattern PLACEHOLDER = Pattern.compile("\u0001(\\d+)\u0002");

    private XWikiRenderer() {
    }

    /** Renders a whole page. {@code baseDir} resolves relative image paths; it may be null. */
    static String render(String source, Path baseDir) {
        String text = source == null ? "" : source.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = text.split("\n", -1);
        StringBuilder body = new StringBuilder();
        renderBlocks(lines, 0, lines.length, body, baseDir, 0);
        return document(body.toString());
    }

    /** Body HTML only (used by tests and by callers that embed the content). */
    static String renderBody(String source, Path baseDir) {
        String text = source == null ? "" : source.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = text.split("\n", -1);
        StringBuilder body = new StringBuilder();
        renderBlocks(lines, 0, lines.length, body, baseDir, 0);
        return body.toString();
    }

    private static void renderBlocks(String[] lines, int from, int to, StringBuilder out, Path baseDir, int depth) {
        int i = from;
        while (i < to) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                i++;
                continue;
            }
            Matcher macro = MACRO_OPEN.matcher(trimmed);
            if (macro.matches() && (CODE_MACROS.contains(macro.group(1)) || CALLOUT_MACROS.contains(macro.group(1)))) {
                i = renderMacro(lines, i, to, macro, out, baseDir, depth);
                continue;
            }
            if (trimmed.startsWith("{{") && MACRO_LINE.matcher(trimmed).matches()) {
                // Macros without a body (for example {{toc/}}) are not rendered; keep a visible marker.
                if (!trimmed.startsWith("{{/") && !trimmed.endsWith("/}}")) {
                    out.append("<p class=\"macro\" style=\"color:#64748b\">").append(escape("[" + trimmed + "]")).append("</p>\n");
                }
                i++;
                continue;
            }
            if (trimmed.matches("-{4,}")) {
                out.append("<hr/>\n");
                i++;
                continue;
            }
            Matcher heading = HEADING.matcher(trimmed);
            if (heading.matches() && !heading.group(2).isBlank()) {
                int level = heading.group(1).length();
                out.append("<h").append(level).append('>')
                        .append(inline(heading.group(2).trim(), baseDir))
                        .append("</h").append(level).append(">\n");
                i++;
                continue;
            }
            if (trimmed.startsWith("|")) {
                int end = i;
                while (end < to && lines[end].trim().startsWith("|")) end++;
                renderTable(lines, i, end, out, baseDir);
                i = end;
                continue;
            }
            if (LIST_ITEM.matcher(trimmed).matches()) {
                i = renderList(lines, i, to, out, baseDir);
                continue;
            }
            i = renderParagraph(lines, i, to, out, baseDir);
        }
    }

    private static int renderMacro(String[] lines, int start, int to, Matcher open, StringBuilder out, Path baseDir, int depth) {
        String name = open.group(1).toLowerCase(Locale.ROOT);
        String params = open.group(2) == null ? "" : open.group(2);
        String rest = open.group(3) == null ? "" : open.group(3);
        String closing = "{{/" + name + "}}";
        int end = start;
        int nesting = 0;
        // Find the closing tag, counting nested macros of the same name.
        for (int j = start; j < to; j++) {
            String content = j == start ? rest : lines[j];
            if (j != start && content.trim().startsWith("{{" + name)) nesting++;
            if (content.contains(closing)) {
                if (nesting == 0) {
                    end = j;
                    break;
                }
                nesting--;
            }
            end = j;
        }
        boolean closed = end < to && lines[end].contains(closing);
        if (CODE_MACROS.contains(name)) {
            StringBuilder code = new StringBuilder();
            if (!rest.isBlank()) code.append(rest.replace(closing, "")).append('\n');
            int contentEnd = closed ? end : to;
            for (int j = start + 1; j < contentEnd; j++) {
                code.append(lines[j]).append('\n');
            }
            if (closed && end == start) {
                // single line: {{code}}text{{/code}}
                code.setLength(0);
                code.append(rest.replace(closing, ""));
            }
            String language = langOf(params);
            out.append("<pre class=\"code\" style=\"background-color:#f8fafc;border:1px solid #e2e8f0;padding:8px 10px\"><code");
            if (!language.isEmpty()) out.append(" class=\"language-").append(escape(language)).append('"');
            out.append('>').append(escape(stripTrailingNewline(code.toString()))).append("</code></pre>\n");
        } else if (depth < MAX_DEPTH) {
            StringBuilder inner = new StringBuilder();
            int innerFrom = start + 1;
            int innerTo = closed ? end : to;
            // Text on the opening line (before the closing tag, if it is on the same line) is part of the body.
            String firstLine = closed && end == start ? rest.replace(closing, "") : rest;
            if (!firstLine.isBlank()) {
                renderBlocks(new String[]{firstLine}, 0, 1, inner, baseDir, depth + 1);
            }
            renderBlocks(lines, innerFrom, innerTo, inner, baseDir, depth + 1);
            // Text on the closing line before the closing tag.
            if (closed && end > start) {
                String lastLine = lines[end].substring(0, lines[end].indexOf(closing));
                if (!lastLine.isBlank()) {
                    renderBlocks(new String[]{lastLine}, 0, 1, inner, baseDir, depth + 1);
                }
            }
            String title = attribute(params, "title");
            String cssClass = "callout callout-" + name;
            out.append("<div class=\"").append(cssClass).append("\" style=\"").append(calloutStyle(name))
                    .append("\">");
            if (!title.isEmpty()) {
                out.append("<div class=\"callout-title\" style=\"font-weight:bold\">").append(escape(title)).append("</div>");
            }
            out.append(inner).append("</div>\n");
        } else {
            out.append("<p class=\"macro\" style=\"color:#64748b\">").append(escape("[" + name + "]")).append("</p>\n");
        }
        return closed ? end + 1 : to;
    }

    private static void renderTable(String[] lines, int from, int to, StringBuilder out, Path baseDir) {
        out.append("<table>\n");
        for (int r = from; r < to; r++) {
            String row = lines[r].trim();
            String inner = row.substring(1);
            if (inner.endsWith("|")) inner = inner.substring(0, inner.length() - 1);
            boolean headerRow = true;
            String[] cells = inner.split("\\|", -1);
            for (String cell : cells) {
                if (!cell.trim().startsWith("=")) {
                    headerRow = false;
                }
            }
            if (r == from && headerRow) out.append("<thead>");
            out.append("<tr>");
            for (String cell : cells) {
                String text = cell.trim();
                boolean header = text.startsWith("=");
                if (header) text = text.substring(1).trim();
                String tag = header ? "th" : "td";
                out.append('<').append(tag).append('>').append(inline(text, baseDir)).append("</").append(tag).append('>');
            }
            out.append("</tr>");
            if (r == from && headerRow) out.append("</thead><tbody>");
            out.append('\n');
        }
        out.append("</tbody></table>\n");
    }

    private static int renderList(String[] lines, int from, int to, StringBuilder out, Path baseDir) {
        List<String> open = new ArrayList<>();
        int i = from;
        while (i < to) {
            String trimmed = lines[i].trim();
            Matcher item = LIST_ITEM.matcher(trimmed);
            if (!item.matches()) break;
            String marker = item.group(1);
            boolean ordered = marker.startsWith("1");
            int level = ordered ? marker.length() / 2 + marker.length() % 2 : marker.length();
            String tag = ordered ? "ol" : "ul";
            while (open.size() > level) {
                out.append("</li></").append(open.remove(open.size() - 1)).append(">\n");
            }
            if (open.size() == level && level > 0 && !open.get(level - 1).equals(tag)) {
                out.append("</li></").append(open.remove(open.size() - 1)).append(">\n");
            }
            if (open.size() == level && level > 0) {
                out.append("</li>\n");
                out.append("<li>").append(inline(item.group(2), baseDir));
            } else {
                // open one nested list per missing level; the first new item goes into the innermost one
                while (open.size() < level) {
                    out.append('<').append(tag).append(">\n");
                    open.add(tag);
                    if (open.size() < level) out.append("<li>\n");
                }
                out.append("<li>").append(inline(item.group(2), baseDir));
            }
            i++;
        }
        while (!open.isEmpty()) {
            out.append("</li></").append(open.remove(open.size() - 1)).append(">\n");
        }
        return i;
    }

    private static int renderParagraph(String[] lines, int from, int to, StringBuilder out, Path baseDir) {
        List<String> parts = new ArrayList<>();
        int i = from;
        while (i < to) {
            String trimmed = lines[i].trim();
            if (trimmed.isEmpty()) break;
            if (i != from && (startsBlock(trimmed))) break;
            parts.add(trimmed);
            i++;
        }
        if (parts.isEmpty()) {
            parts.add(lines[from].trim());
            i = from + 1;
        }
        String joined = String.join(" ", parts);
        if (joined.startsWith("(((") && joined.endsWith(")))") && joined.length() >= 6) {
            out.append("<blockquote><p>").append(inline(joined.substring(3, joined.length() - 3), baseDir))
                    .append("</p></blockquote>\n");
        } else {
            out.append("<p>").append(inline(joined, baseDir)).append("</p>\n");
        }
        return i;
    }

    private static boolean startsBlock(String trimmed) {
        if (trimmed.startsWith("|") || trimmed.matches("-{4,}")) return true;
        if (HEADING.matcher(trimmed).matches()) return true;
        if (LIST_ITEM.matcher(trimmed).matches()) return true;
        Matcher macro = MACRO_OPEN.matcher(trimmed);
        return macro.matches() && (CODE_MACROS.contains(macro.group(1)) || CALLOUT_MACROS.contains(macro.group(1)));
    }

    /** Inline markup. Literal and escaped parts are protected first so their characters are not reinterpreted. */
    static String inline(String text, Path baseDir) {
        List<String> protectedParts = new ArrayList<>();
        String work = text;

        Matcher literal = LITERAL.matcher(work);
        StringBuilder sb = new StringBuilder();
        while (literal.find()) {
            literal.appendReplacement(sb, Matcher.quoteReplacement(protect(protectedParts,
                    "<code>" + escape(literal.group(1)) + "</code>")));
        }
        literal.appendTail(sb);
        work = sb.toString();

        Matcher escaped = ESCAPED_CHAR.matcher(work);
        sb = new StringBuilder();
        while (escaped.find()) {
            escaped.appendReplacement(sb, Matcher.quoteReplacement(protect(protectedParts, escape(escaped.group(1)))));
        }
        escaped.appendTail(sb);
        work = sb.toString();

        Matcher link = LINK.matcher(work);
        sb = new StringBuilder();
        while (link.find()) {
            link.appendReplacement(sb, Matcher.quoteReplacement(protect(protectedParts, linkHtml(link.group(1), baseDir))));
        }
        link.appendTail(sb);
        work = sb.toString();

        work = escape(work);
        work = work.replace("\\\\", "<br/>");
        work = BOLD.matcher(work).replaceAll("<strong>$1</strong>");
        work = ITALIC.matcher(work).replaceAll("<em>$1</em>");
        work = UNDERLINE.matcher(work).replaceAll("<u>$1</u>");
        work = STRIKE.matcher(work).replaceAll("<s>$1</s>");
        work = MONOSPACE.matcher(work).replaceAll("<code>$1</code>");

        Matcher restore = PLACEHOLDER.matcher(work);
        sb = new StringBuilder();
        while (restore.find()) {
            restore.appendReplacement(sb, Matcher.quoteReplacement(protectedParts.get(Integer.parseInt(restore.group(1)))));
        }
        restore.appendTail(sb);
        return sb.toString();
    }

    private static String protect(List<String> store, String html) {
        store.add(html);
        return "\u0001" + (store.size() - 1) + "\u0002";
    }

    private static String linkHtml(String content, Path baseDir) {
        String label;
        String target;
        int separator = content.indexOf(">>");
        if (separator >= 0) {
            label = content.substring(0, separator).trim();
            target = content.substring(separator + 2).trim();
        } else {
            label = content.trim();
            target = content.trim();
        }
        if (target.startsWith("image:")) {
            String name = target.substring("image:".length()).trim();
            String src = imageSource(name, baseDir);
            String alt = label.startsWith("image:") ? name : label;
            return src == null ? "<span class=\"missing\" style=\"color:#dc2626\">" + escape(name) + "</span>"
                    : "<img src=\"" + escape(src) + "\" alt=\"" + escape(alt) + "\"/>";
        }
        String lower = target.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
            return "<a href=\"" + escape(target) + "\">" + escape(label) + "</a>";
        }
        // Links to other wiki pages are shown as text: the viewer does not browse the wiki.
        return "<span class=\"ref\" style=\"color:#334155\">" + escape(label) + "</span>";
    }

    private static String imageSource(String name, Path baseDir) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) return name;
        if (baseDir == null) return null;
        try {
            Path root = baseDir.toAbsolutePath().normalize();
            Path file = root.resolve(name).normalize();
            if (!file.startsWith(root) || !file.toFile().isFile()) return null;
            return file.toUri().toString();
        } catch (RuntimeException invalidPath) {
            return null;
        }
    }

    /** Swing's HTML viewer ignores class selectors, so the callout colours are written inline. */
    static String calloutStyle(String name) {
        return switch (name) {
            case "warning" -> "background-color:#fffbeb;border:1px solid #fde68a;padding:6px 10px";
            case "error" -> "background-color:#fef2f2;border:1px solid #fecaca;padding:6px 10px";
            case "success" -> "background-color:#f0fdf4;border:1px solid #bbf7d0;padding:6px 10px";
            case "note", "important" -> "background-color:#f8fafc;border:1px solid #e2e8f0;padding:6px 10px";
            default -> "background-color:#eff6ff;border:1px solid #bfdbfe;padding:6px 10px";
        };
    }

    static String attribute(String params, String name) {
        if (params == null) return "";
        Matcher matcher = Pattern.compile(name + "=\"([^\"]*)\"").matcher(params);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String langOf(String params) {
        String language = attribute(params, "language");
        return language.isEmpty() ? attribute(params, "lang") : language;
    }

    private static String stripTrailingNewline(String value) {
        return value.endsWith("\n") ? value.substring(0, value.length() - 1) : value;
    }

    static String escape(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    static String document(String body) {
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><style>" + CSS + "</style></head><body>"
                + "<main class=\"page\">" + body + "</main></body></html>";
    }

    static final String CSS = """
            body{margin:0;font-family:'Segoe UI',Helvetica,Arial,sans-serif;font-size:14px;line-height:1.6;color:#0f172a;background:#ffffff}
            .page{max-width:900px;margin:0 auto;padding:20px 28px}
            h1{font-size:26px;border-bottom:1px solid #e2e8f0;padding-bottom:6px}
            h2{font-size:21px;border-bottom:1px solid #e2e8f0;padding-bottom:4px}
            h3{font-size:17px} h4{font-size:15px} h5{font-size:14px} h6{font-size:13px;color:#475569}
            p{margin:8px 0} a{color:#1d7a4a;text-decoration:none} a:hover{text-decoration:underline}
            code{font-family:Menlo,Consolas,monospace;background:#f1f5f9;border-radius:4px;padding:1px 4px;font-size:90%}
            pre.code{background:#f8fafc;border:1px solid #e2e8f0;border-radius:6px;padding:10px 12px;overflow:auto}
            pre.code code{background:none;padding:0;font-size:13px}
            table{border-collapse:collapse;margin:10px 0;width:100%}
            th,td{border:1px solid #e2e8f0;padding:6px 10px;text-align:left;vertical-align:top}
            th{background:#f4f6f8;font-weight:600}
            blockquote{margin:10px 0;padding:6px 14px;border-left:4px solid #34b36b;color:#334155;background:#f8fafc}
            hr{border:0;border-top:1px solid #e2e8f0;margin:18px 0}
            img{max-width:100%}
            .callout{border-radius:6px;padding:8px 12px;margin:10px 0;border:1px solid #bfdbfe;background:#eff6ff}
            .callout-title{font-weight:600;margin-bottom:4px}
            .callout-warning{border-color:#fde68a;background:#fffbeb}
            .callout-error{border-color:#fecaca;background:#fef2f2}
            .callout-success{border-color:#bbf7d0;background:#f0fdf4}
            .callout-note,.callout-important{border-color:#e2e8f0;background:#f8fafc}
            .macro{color:#64748b;font-style:italic}
            .ref{color:#334155;border-bottom:1px dotted #94a3b8}
            .missing{color:#dc2626}
            """;
}
