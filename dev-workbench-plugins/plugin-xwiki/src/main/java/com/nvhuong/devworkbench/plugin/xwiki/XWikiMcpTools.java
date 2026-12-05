package com.nvhuong.devworkbench.plugin.xwiki;

import com.nvhuong.devworkbench.plugin.api.McpToolContribution;
import com.nvhuong.devworkbench.plugin.api.PluginContext;
import com.nvhuong.devworkbench.plugin.api.PluginStorage;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * MCP tools of the XWiki plugin, so AI clients can read a folder of XWiki pages: list its files, search the pages
 * and read one page as Markdown (rendered by XWiki Rendering), as its wiki source or as XHTML, with its attachments.
 * All tools are read-only. Without a {@code folder} argument they use the folder last opened in the XWiki viewer.
 */
final class XWikiMcpTools {
    static final int DEFAULT_LIMIT = 200;
    static final int MAX_LIMIT = XWikiFiles.MAX_FILES;
    static final int DEFAULT_MAX_CHARS = 40_000;
    static final int MAX_CHARS = 1_000_000;
    private static final int SNIPPETS_PER_FILE = 3;
    private static final int SNIPPET_LENGTH = 200;

    /** Opens an HTML file in a browser; replaced in tests. */
    @FunctionalInterface
    interface Opener {
        void open(Path file, String browser) throws IOException;
    }

    private final PluginStorage storage;
    private final Opener opener;

    XWikiMcpTools(PluginStorage storage) {
        this(storage, XWikiBrowserLauncher::open);
    }

    XWikiMcpTools(PluginStorage storage, Opener opener) {
        this.storage = storage == null ? PluginStorage.noop() : storage;
        this.opener = opener;
    }

    static void register(PluginContext context) {
        for (McpToolContribution tool : new XWikiMcpTools(context.storage()).tools()) {
            context.registerMcpTool(tool);
        }
    }

    List<McpToolContribution> tools() {
        Map<String, Object> folder = Map.of("type", "string", "description",
                "Absolute path of the folder with XWiki pages (.xwiki, .wiki or XWiki XML exports). "
                        + "Defaults to the folder last opened in the DevWorkbench XWiki viewer.");
        return List.of(
                new McpToolContribution("xwiki_list_files", "List files of an XWiki folder",
                        "Lists the files of the folder (hidden files skipped) with their kind: page (.xwiki, .wiki, "
                                + "XWiki XML export), image, text, pdf or binary. Use the returned path with "
                                + "xwiki_read_page.",
                        schema(Map.of(
                                "folder", folder,
                                "filter", Map.of("type", "string",
                                        "description", "Optional case-insensitive substring of the relative path."),
                                "kind", Map.of("type", "string", "enum", List.of("page", "image", "text", "pdf", "binary"),
                                        "description", "Only files of this kind."),
                                "limit", Map.of("type", "integer", "minimum", 1, "maximum", MAX_LIMIT,
                                        "description", "Maximum files to return (default " + DEFAULT_LIMIT + ").")),
                                List.of()),
                        true, this::listFiles),
                new McpToolContribution("xwiki_search", "Search XWiki pages",
                        "Finds pages (and text files) of the folder whose title or wiki source contains every word "
                                + "of the query, case-insensitively. Returns the best matches with short snippets.",
                        schema(Map.of(
                                "query", string("Words to look for, e.g. 'OTP confirmation-service'."),
                                "folder", folder,
                                "limit", Map.of("type", "integer", "minimum", 1, "maximum", 100,
                                        "description", "Maximum pages to return (default 20).")),
                                List.of("query")),
                        true, this::search),
                new McpToolContribution("xwiki_read_page", "Read an XWiki page",
                        "Reads one page of the folder. format=markdown (default) renders the page with XWiki "
                                + "Rendering (macros such as info, warning, toc, code run like on the wiki; PlantUML "
                                + "diagrams are kept as ```plantuml source) and converts it to Markdown; "
                                + "format=source returns the raw wiki syntax; format=html returns the rendered XHTML. "
                                + "Text files are returned as they are. Long content is paged with offset/maxChars. "
                                + "Set attachment to read one attachment of an XML export: text attachments are "
                                + "returned, other files are saved and their local path is returned.",
                        schema(Map.of(
                                "path", string("File path relative to the folder (as listed by xwiki_list_files), "
                                        + "or an absolute path inside the folder."),
                                "folder", folder,
                                "format", Map.of("type", "string", "enum", List.of("markdown", "source", "html"),
                                        "description", "Output format for pages (default markdown)."),
                                "attachment", Map.of("type", "string",
                                        "description", "Optional attachment file name to read instead of the page."),
                                "offset", Map.of("type", "integer", "minimum", 0,
                                        "description", "Character offset to start from (default 0)."),
                                "maxChars", Map.of("type", "integer", "minimum", 1000, "maximum", MAX_CHARS,
                                        "description", "Maximum characters of content (default " + DEFAULT_MAX_CHARS + ").")),
                                List.of("path")),
                        true, this::readPage),
                new McpToolContribution("xwiki_open_page", "Open an XWiki page in a web browser",
                        "Opens a page for the user to read in a web browser on this computer (Chrome, Edge, Firefox, "
                                + "Safari or the default browser). The page is rendered like on the wiki - wiki "
                                + "styles, macros, PlantUML diagrams drawn as images - into a stand-alone HTML file "
                                + "with its images embedded. Other files (images, PDF) are opened as they are. "
                                + "Returns the HTML file path and URL.",
                        schema(Map.of(
                                "path", string("File path relative to the folder (as listed by xwiki_list_files), "
                                        + "or an absolute path inside the folder."),
                                "folder", folder,
                                "browser", Map.of("type", "string", "enum", XWikiBrowserLauncher.BROWSERS,
                                        "description", "Browser to use (default: the system default browser).")),
                                List.of("path")),
                        true, this::openPage),
                new McpToolContribution("xwiki_export_pdf", "Save an XWiki page as PDF",
                        "Renders a page like the wiki (styles, macros, PlantUML diagrams as vector images) and saves "
                                + "it as an A4 PDF with page numbers. The file is written to outputDir (default: the "
                                + "user's Downloads folder) as '<page title>.pdf'; an existing file is never replaced, "
                                + "a number is added instead. Set open=true to show the PDF afterwards, in the "
                                + "default PDF viewer or in the given browser. Returns the PDF path.",
                        schema(Map.of(
                                "path", string("Page path relative to the folder (as listed by xwiki_list_files), "
                                        + "or an absolute path inside the folder."),
                                "folder", folder,
                                "outputDir", Map.of("type", "string",
                                        "description", "Absolute folder for the PDF (default: ~/Downloads)."),
                                "open", Map.of("type", "boolean",
                                        "description", "Open the PDF after saving it (default false)."),
                                "browser", Map.of("type", "string", "enum", XWikiBrowserLauncher.BROWSERS,
                                        "description", "With open=true: browser to show the PDF in "
                                                + "(default: the system PDF viewer).")),
                                List.of("path")),
                        true, this::exportPdf));
    }

    Map<String, Object> exportPdf(Map<String, Object> arguments) throws IOException {
        Path folder = folder(arguments);
        Path file = inside(folder, required(arguments, "path"));
        if (XWikiFiles.kindOf(file) != XWikiFiles.Kind.PAGE) {
            throw new IllegalArgumentException("only XWiki pages can be saved as PDF: " + file.getFileName());
        }
        String browser = Optional.ofNullable(optional(arguments, "browser")).orElse("default").toLowerCase(Locale.ROOT);
        if (!XWikiBrowserLauncher.BROWSERS.contains(browser)) {
            throw new IllegalArgumentException("browser must be one of " + XWikiBrowserLauncher.BROWSERS);
        }
        Path outputDir = outputDir(optional(arguments, "outputDir"));
        XWikiFiles.Page page = XWikiFiles.read(file, true);
        Path pdf = XWikiPdf.newFile(outputDir, page.title());
        XWikiPdf.write(XWikiHtml.renderPrintPage(page), page.directory(), pdf);
        boolean open = Boolean.parseBoolean(String.valueOf(arguments == null ? null : arguments.get("open")));
        if (open) opener.open(pdf, browser);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("saved", true);
        response.put("path", slashes(folder.relativize(file)));
        response.put("title", page.title());
        response.put("file", pdf.toString());
        response.put("url", pdf.toUri().toString());
        response.put("size", Files.size(pdf));
        response.put("opened", open);
        return response;
    }

    /** The folder for PDF files: the given absolute folder, the user's Downloads folder, or the plugin data folder. */
    Path outputDir(String value) throws IOException {
        if (value != null) {
            Path dir = Path.of(value);
            if (!dir.isAbsolute()) throw new IllegalArgumentException("outputDir must be an absolute path");
            return Files.createDirectories(dir.normalize());
        }
        Path downloads = Path.of(System.getProperty("user.home", ""), "Downloads");
        if (Files.isDirectory(downloads)) return downloads;
        return Files.createDirectories(exportFolder(storage).resolveSibling("pdf"));
    }

    Map<String, Object> openPage(Map<String, Object> arguments) throws IOException {
        Path folder = folder(arguments);
        Path file = inside(folder, required(arguments, "path"));
        String browser = Optional.ofNullable(optional(arguments, "browser")).orElse("default").toLowerCase(Locale.ROOT);
        if (!XWikiBrowserLauncher.BROWSERS.contains(browser)) {
            throw new IllegalArgumentException("browser must be one of " + XWikiBrowserLauncher.BROWSERS);
        }
        Path target = file;
        String title = String.valueOf(file.getFileName());
        if (XWikiFiles.kindOf(file) == XWikiFiles.Kind.PAGE) {
            XWikiFiles.Page page = XWikiFiles.read(file, true);
            title = page.title();
            target = XWikiExport.write(XWikiHtml.renderPage(page), page.directory(), title, exportFolder(storage));
        }
        opener.open(target, browser);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("opened", true);
        response.put("browser", browser);
        response.put("path", slashes(folder.relativize(file)));
        response.put("title", title);
        response.put("file", target.toString());
        response.put("url", target.toUri().toString());
        return response;
    }

    /** Where pages for the browser are written: the plugin data folder, or a temporary folder without one. */
    static Path exportFolder(PluginStorage storage) throws IOException {
        Path data = storage == null ? null : storage.dataDirectory();
        if (data != null && data.isAbsolute()) return data.resolve("browser");
        return Files.createDirectories(Path.of(System.getProperty("java.io.tmpdir"), "dev-workbench-xwiki-browser"));
    }

    Map<String, Object> listFiles(Map<String, Object> arguments) throws IOException {
        Path folder = folder(arguments);
        String filter = optional(arguments, "filter");
        String needle = filter == null ? null : filter.toLowerCase(Locale.ROOT);
        String kind = optional(arguments, "kind");
        int limit = Math.max(1, Math.min(MAX_LIMIT, integer(arguments, "limit", DEFAULT_LIMIT)));
        List<Map<String, Object>> files = new ArrayList<>();
        int matched = 0;
        for (Path relative : XWikiFiles.listFiles(folder)) {
            if (needle != null && !slashes(relative).toLowerCase(Locale.ROOT).contains(needle)) continue;
            Path file = folder.resolve(relative);
            String fileKind = kindName(XWikiFiles.kindOf(file));
            if (kind != null && !kind.equalsIgnoreCase(fileKind)) continue;
            matched++;
            if (files.size() >= limit) continue;
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("path", slashes(relative));
            entry.put("kind", fileKind);
            entry.put("size", Files.size(file));
            files.add(entry);
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("folder", folder.toString());
        response.put("files", files);
        response.put("count", files.size());
        response.put("matched", matched);
        response.put("truncated", matched > files.size());
        return response;
    }

    Map<String, Object> search(Map<String, Object> arguments) throws IOException {
        Path folder = folder(arguments);
        String query = required(arguments, "query");
        List<String> words = new ArrayList<>();
        for (String word : query.toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!word.isBlank()) words.add(word);
        }
        int limit = Math.max(1, Math.min(100, integer(arguments, "limit", 20)));
        List<Map<String, Object>> results = new ArrayList<>();
        for (Path relative : XWikiFiles.listFiles(folder)) {
            Path file = folder.resolve(relative);
            XWikiFiles.Kind kind = XWikiFiles.kindOf(file);
            if (kind != XWikiFiles.Kind.PAGE && kind != XWikiFiles.Kind.TEXT) continue;
            String title;
            String text;
            try {
                if (kind == XWikiFiles.Kind.PAGE) {
                    XWikiFiles.Page page = XWikiFiles.read(file, false);
                    title = page.title();
                    text = page.source();
                } else {
                    XWikiFiles.checkSize(file);
                    title = String.valueOf(file.getFileName());
                    text = Files.readString(file, StandardCharsets.UTF_8);
                }
            } catch (IOException unreadable) {
                continue;
            }
            String haystack = (title + "\n" + text).toLowerCase(Locale.ROOT);
            int score = 0;
            boolean all = true;
            for (String word : words) {
                int count = occurrences(haystack, word);
                if (count == 0) {
                    all = false;
                    break;
                }
                score += count + (title.toLowerCase(Locale.ROOT).contains(word) ? 10 : 0);
            }
            if (!all) continue;
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("path", slashes(relative));
            result.put("title", title);
            result.put("kind", kindName(kind));
            result.put("score", score);
            result.put("snippets", snippets(text, words));
            results.add(result);
        }
        results.sort(Comparator.comparingInt((Map<String, Object> result) -> (Integer) result.get("score")).reversed());
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("folder", folder.toString());
        response.put("query", query);
        response.put("matched", results.size());
        response.put("results", results.size() > limit ? results.subList(0, limit) : results);
        return response;
    }

    Map<String, Object> readPage(Map<String, Object> arguments) throws Exception {
        Path folder = folder(arguments);
        Path file = inside(folder, required(arguments, "path"));
        String format = Optional.ofNullable(optional(arguments, "format")).orElse("markdown").toLowerCase(Locale.ROOT);
        if (!List.of("markdown", "source", "html").contains(format)) {
            throw new IllegalArgumentException("format must be markdown, source or html");
        }
        int offset = Math.max(0, integer(arguments, "offset", 0));
        int maxChars = Math.max(1000, Math.min(MAX_CHARS, integer(arguments, "maxChars", DEFAULT_MAX_CHARS)));
        XWikiFiles.Kind kind = XWikiFiles.kindOf(file);
        String attachmentName = optional(arguments, "attachment");

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("path", slashes(folder.relativize(file)));
        response.put("kind", kindName(kind));
        if (kind == XWikiFiles.Kind.PAGE) {
            XWikiFiles.Page page = XWikiFiles.read(file, true);
            if (attachmentName != null) return attachment(page, attachmentName, offset, maxChars, response);
            response.put("title", page.title());
            if (!page.location().isBlank()) response.put("space", page.location());
            response.put("syntax", page.syntax().isBlank() ? "xwiki/2.1" : page.syntax());
            response.put("format", format);
            response.put("attachments", attachments(page));
            page(response, content(page, format), offset, maxChars);
            return response;
        }
        if (attachmentName != null) throw new IllegalArgumentException("only pages have attachments");
        if (kind == XWikiFiles.Kind.TEXT) {
            XWikiFiles.checkSize(file);
            try {
                page(response, Files.readString(file, StandardCharsets.UTF_8), offset, maxChars);
                return response;
            } catch (MalformedInputException notText) {
                response.put("kind", "binary");
            }
        }
        response.put("size", Files.size(file));
        response.put("file", file.toString());
        response.put("note", "Not a page or text file; open it from the local path.");
        return response;
    }

    private static String content(XWikiFiles.Page page, String format) throws Exception {
        if (format.equals("source")) return page.source();
        boolean renderable = page.syntax().isBlank() || XWikiRendering.canParse(page.syntax());
        if (!renderable) return page.source();
        if (format.equals("html")) return XWikiRendering.toTextXhtml(page.source(), page.syntax());
        String markdown = XWikiMarkdown.fromXhtml(XWikiRendering.toTextXhtml(page.source(), page.syntax()));
        return "# " + page.title() + "\n\n" + markdown;
    }

    private static Map<String, Object> attachment(XWikiFiles.Page page, String name, int offset, int maxChars,
                                                  Map<String, Object> response) throws IOException {
        Path found = null;
        for (Path attachment : page.attachments()) {
            if (String.valueOf(attachment.getFileName()).equals(name)) found = attachment;
        }
        if (found == null) {
            throw new IllegalArgumentException("attachment not found: " + name + "; available: "
                    + page.attachments().stream().map(path -> String.valueOf(path.getFileName())).toList());
        }
        XWikiFiles.Kind kind = XWikiFiles.kindOf(found);
        response.put("attachment", name);
        response.put("kind", kindName(kind));
        response.put("size", Files.size(found));
        if (kind == XWikiFiles.Kind.TEXT) {
            try {
                page(response, Files.readString(found, StandardCharsets.UTF_8), offset, maxChars);
                return response;
            } catch (MalformedInputException notText) {
                response.put("kind", "binary");
            }
        }
        response.put("file", found.toString());
        response.put("note", "Saved to a temporary file; open it from the local path.");
        return response;
    }

    private static List<Map<String, Object>> attachments(XWikiFiles.Page page) throws IOException {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Path attachment : page.attachments()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", String.valueOf(attachment.getFileName()));
            entry.put("kind", kindName(XWikiFiles.kindOf(attachment)));
            entry.put("size", Files.size(attachment));
            list.add(entry);
        }
        return list;
    }

    /** Puts the requested window of {@code content} into the response, with paging hints. */
    private static void page(Map<String, Object> response, String content, int offset, int maxChars) {
        int start = Math.min(offset, content.length());
        int end = Math.min(content.length(), start + maxChars);
        response.put("content", content.substring(start, end));
        response.put("totalChars", content.length());
        response.put("offset", start);
        response.put("truncated", end < content.length());
        if (end < content.length()) response.put("nextOffset", end);
    }

    private static List<String> snippets(String text, List<String> words) {
        List<String> snippets = new ArrayList<>();
        String lower = text.toLowerCase(Locale.ROOT);
        String first = words.isEmpty() ? "" : words.get(0);
        int from = 0;
        while (snippets.size() < SNIPPETS_PER_FILE && !first.isEmpty()) {
            int at = lower.indexOf(first, from);
            if (at < 0) break;
            int lineStart = text.lastIndexOf('\n', at) + 1;
            int lineEnd = text.indexOf('\n', at);
            if (lineEnd < 0) lineEnd = text.length();
            String line = text.substring(lineStart, lineEnd).strip();
            if (line.length() > SNIPPET_LENGTH) {
                int center = at - lineStart;
                int begin = Math.max(0, Math.min(line.length() - SNIPPET_LENGTH, center - SNIPPET_LENGTH / 2));
                line = (begin > 0 ? "…" : "") + line.substring(begin, Math.min(line.length(), begin + SNIPPET_LENGTH)) + "…";
            }
            if (!line.isEmpty() && !snippets.contains(line)) snippets.add(line);
            from = lineEnd + 1;
        }
        return snippets;
    }

    private static int occurrences(String text, String word) {
        int count = 0;
        for (int at = text.indexOf(word); at >= 0; at = text.indexOf(word, at + word.length())) count++;
        return count;
    }

    /** The folder argument, or the folder last opened in the viewer. */
    Path folder(Map<String, Object> arguments) {
        String value = optional(arguments, "folder");
        if (value == null) {
            try {
                value = storage.readString(XWikiFiles.LAST_FOLDER_FILE).map(String::trim).filter(s -> !s.isEmpty())
                        .orElse(null);
            } catch (IOException | RuntimeException unreadable) {
                value = null;
            }
        }
        if (value == null) {
            throw new IllegalArgumentException("folder is required: no folder has been opened in the XWiki viewer yet");
        }
        Path folder = Path.of(value).toAbsolutePath().normalize();
        if (!Files.isDirectory(folder)) throw new IllegalArgumentException("Folder not found: " + folder);
        return folder;
    }

    /** A file of the folder; paths that leave the folder are refused. */
    static Path inside(Path folder, String path) {
        Path candidate = Path.of(path);
        Path file = (candidate.isAbsolute() ? candidate : folder.resolve(candidate)).toAbsolutePath().normalize();
        if (!file.startsWith(folder)) throw new IllegalArgumentException("path must be inside the folder " + folder);
        if (!Files.isRegularFile(file)) throw new IllegalArgumentException("File not found: " + path);
        return file;
    }

    private static String kindName(XWikiFiles.Kind kind) {
        return kind.name().toLowerCase(Locale.ROOT);
    }

    private static String slashes(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        schema.put("additionalProperties", false);
        return schema;
    }

    private static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description, "minLength", 1);
    }

    private static String required(Map<String, Object> arguments, String name) {
        String value = optional(arguments, name);
        if (value == null) throw new IllegalArgumentException(name + " is required");
        return value;
    }

    private static String optional(Map<String, Object> arguments, String name) {
        Object value = arguments == null ? null : arguments.get(name);
        return value == null || String.valueOf(value).isBlank() ? null : String.valueOf(value).trim();
    }

    private static int integer(Map<String, Object> arguments, String name, int defaultValue) {
        Object value = arguments == null ? null : arguments.get(name);
        if (value == null) return defaultValue;
        return value instanceof Number number ? number.intValue() : Integer.parseInt(String.valueOf(value).trim());
    }
}
