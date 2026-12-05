package com.nvhuong.devworkbench.plugin.xwiki;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.text.Normalizer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes a rendered page as a stand-alone HTML file for a web browser. Local images (page images, attachments,
 * PlantUML diagrams, message icons) are embedded as data URIs, so the file keeps working after the temporary files
 * of the viewer or of the MCP server are gone. Other relative links resolve against the page folder.
 */
final class XWikiExport {
    static final long MAX_EMBEDDED_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final Pattern IMAGE_SOURCE = Pattern.compile("(<img\\b[^>]*?\\bsrc=\")([^\"]+)(\")");

    private XWikiExport() {
    }

    /** Writes the page into {@code folder} (created if needed) and returns the file. */
    static Path write(String pageHtml, Path baseDir, String title, Path folder) throws IOException {
        Files.createDirectories(folder);
        Path file = resolve(folder, fileName(title) + ".html");
        Files.writeString(file, standalone(pageHtml, baseDir), StandardCharsets.UTF_8);
        return file;
    }

    /** The page with local images embedded and a base for the remaining relative links. */
    static String standalone(String pageHtml, Path baseDir) {
        Matcher matcher = IMAGE_SOURCE.matcher(pageHtml);
        StringBuilder out = new StringBuilder(pageHtml.length());
        while (matcher.find()) {
            String embedded = dataUri(matcher.group(2), baseDir);
            String source = embedded == null ? matcher.group(2) : embedded;
            matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(1) + source + matcher.group(3)));
        }
        matcher.appendTail(out);
        String html = out.toString();
        if (baseDir != null && !html.contains("<base ")) {
            html = html.replaceFirst("<head>", Matcher.quoteReplacement(
                    "<head><base href=\"" + XWikiHtml.escape(baseDir.toUri().toString()) + "\"/>"));
        }
        return html;
    }

    /** A data URI for a local image, or null for remote, missing, too large or unknown images. */
    static String dataUri(String source, Path baseDir) {
        String src = source.replace("&amp;", "&");
        String lower = src.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:") || lower.startsWith("http:") || lower.startsWith("https:")) return null;
        try {
            Path file;
            if (lower.startsWith("file:")) {
                file = Path.of(URI.create(src));
            } else if (baseDir != null && !src.contains(":")) {
                file = baseDir.resolve(URLDecoder.decode(src, StandardCharsets.UTF_8)).normalize();
            } else {
                return null;
            }
            String type = mimeType(file);
            if (type == null || !Files.isRegularFile(file) || Files.size(file) > MAX_EMBEDDED_IMAGE_BYTES) return null;
            return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(file));
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    private static String mimeType(Path file) {
        String name = String.valueOf(file.getFileName()).toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".gif")) return "image/gif";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".bmp")) return "image/bmp";
        return null;
    }

    /** {@code folder/name}, without accents when the file system encoding cannot store the name as it is. */
    static Path resolve(Path folder, String name) {
        try {
            return folder.resolve(name);
        } catch (InvalidPathException unsupported) {
            return folder.resolve(ascii(name));
        }
    }

    /** The text without accents ("Cài đặt" becomes "Cai dat"); other non-ASCII characters become "-". */
    static String ascii(String text) {
        String folded = Normalizer.normalize(text.replace('Đ', 'D').replace('đ', 'd'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        return folded.replaceAll("[^\\x20-\\x7E]+", "-");
    }

    /** A safe file name from the page title. */
    static String fileName(String title) {
        // Letters, digits, spaces and . _ - only: the name ends up on command lines (cmd treats & | ^ specially).
        String name = title == null ? "" : title.strip().replaceAll("[^\\p{L}\\p{N} ._-]+", "-");
        name = name.replaceAll("\\s+", " ").replaceAll("^[.\\- ]+|[.\\- ]+$", "");
        if (name.isEmpty()) name = "page";
        return name.length() > 80 ? name.substring(0, 80).strip() : name;
    }
}
