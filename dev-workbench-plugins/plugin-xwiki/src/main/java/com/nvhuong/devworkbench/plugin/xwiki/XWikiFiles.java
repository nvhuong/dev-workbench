package com.nvhuong.devworkbench.plugin.xwiki;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.Set;

/**
 * Lists every file in a folder and reads XWiki pages. Plain pages use the extensions .xwiki and .wiki; XML exports
 * (xwikidoc, as found in XAR packages) are read through their content, syntax and attachment elements. Attachments
 * of an XML export are written to a temporary folder so that images in the page resolve like in a normal folder.
 */
final class XWikiFiles {
    /** Plugin storage file that remembers the folder last opened in the viewer; the MCP tools use it too. */
    static final String LAST_FOLDER_FILE = "last-folder.txt";
    static final int MAX_FILES = 5000;
    static final int MAX_DEPTH = 8;
    static final long MAX_FILE_BYTES = 20L * 1024 * 1024;

    private static final Pattern UNESCAPED_DOT = Pattern.compile("(?<!\\\\)\\.");
    private static final Set<String> IMAGE_EXTENSIONS = Set.of(".png", ".jpg", ".jpeg", ".gif", ".bmp", ".webp", ".svg");
    private static final Set<String> TEXT_EXTENSIONS = Set.of(".txt", ".md", ".xml", ".json", ".csv", ".tsv", ".log",
            ".java", ".groovy", ".py", ".js", ".css", ".html", ".htm", ".properties", ".yaml", ".yml", ".vm", ".sql",
            ".sh", ".ini", ".conf");

    /** How a file is shown. */
    enum Kind { PAGE, IMAGE, TEXT, PDF, BINARY }

    /**
     * A page ready to display. {@code location} is the wiki space ("Main.Sub") when known; attachments are files that
     * were written to {@link #directory()}.
     */
    record Page(String title, String source, String syntax, String location, Path directory, List<Path> attachments) {
    }

    private XWikiFiles() {
    }

    /** Relative paths of the visible files below {@code root}, sorted; capped at {@link #MAX_FILES}. */
    static List<Path> listFiles(Path root) throws IOException {
        if (root == null || !Files.isDirectory(root)) return List.of();
        List<Path> files = new ArrayList<>();
        Files.walkFileTree(root, EnumSet.of(FileVisitOption.FOLLOW_LINKS), MAX_DEPTH, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                return !dir.equals(root) && isHidden(dir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isRegularFile() && !isHidden(file)) files.add(root.relativize(file));
                return files.size() >= MAX_FILES ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException failure) {
                return FileVisitResult.CONTINUE;
            }
        });
        Collections.sort(files);
        return files;
    }

    /** True for files with the .xwiki extension, which the viewer lists first and in normal colors. */
    static boolean isXWikiFile(Path file) {
        Path name = file.getFileName();
        return name != null && name.toString().toLowerCase(Locale.ROOT).endsWith(".xwiki");
    }

    /** The files with .xwiki pages first, then the other files; each group keeps its path order. */
    static List<Path> xwikiFirst(List<Path> files) {
        List<Path> ordered = new ArrayList<>(files);
        ordered.sort(Comparator.comparing((Path file) -> !isXWikiFile(file)));
        return ordered;
    }

    /** Decides how a file is shown from its name, and for .xml files from its content. */
    static Kind kindOf(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".xwiki") || name.endsWith(".wiki")) return Kind.PAGE;
        if (name.endsWith(".xml") && looksLikeXWikiDocument(file)) return Kind.PAGE;
        if (hasExtension(name, IMAGE_EXTENSIONS)) return Kind.IMAGE;
        if (name.endsWith(".pdf")) return Kind.PDF;
        if (hasExtension(name, TEXT_EXTENSIONS)) return Kind.TEXT;
        return Kind.BINARY;
    }

    /**
     * The page file of {@code files} (paths relative to the folder) that a wiki reference such as
     * {@code Main.Sub.WebHome}, {@code wiki:Main.Setup} or {@code Setup} points to. A file whose path matches the
     * spaces wins; otherwise the first page with the same name.
     */
    static Optional<Path> findPage(List<Path> files, String reference) {
        String document = reference.contains(":") ? reference.substring(reference.lastIndexOf(':') + 1) : reference;
        List<String> parts = new ArrayList<>();
        for (String part : UNESCAPED_DOT.split(document)) {
            if (!part.isBlank()) parts.add(part.replace("\\.", "."));
        }
        if (parts.isEmpty()) return Optional.empty();
        if (parts.size() > 1 && parts.get(parts.size() - 1).equals("WebHome")) parts.remove(parts.size() - 1);
        String joined = String.join("/", parts);
        String dotted = String.join(".", parts);
        String pageName = parts.get(parts.size() - 1);

        Path byName = null;
        for (Path file : files) {
            String name = file.toString().replace('\\', '/');
            String lower = name.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".xwiki") && !lower.endsWith(".wiki") && !lower.endsWith(".xml")) continue;
            String path = name.substring(0, name.lastIndexOf('.'));
            if (path.equals(joined) || path.endsWith("/" + joined) || path.equals(joined + "/WebHome")
                    || path.endsWith("/" + joined + "/WebHome") || path.equals(dotted) || path.endsWith("/" + dotted)) {
                return Optional.of(file);
            }
            String fileName = path.substring(path.lastIndexOf('/') + 1);
            if (byName == null && fileName.equals(pageName)) byName = file;
        }
        return Optional.ofNullable(byName);
    }

    static Page read(Path file) throws IOException {
        return read(file, true);
    }

    /**
     * Reads a page. With {@code extractAttachments} false the attachments of an XML export are skipped, which is
     * enough to search the text and avoids writing temporary files.
     */
    static Page read(Path file, boolean extractAttachments) throws IOException {
        checkSize(file);
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".xml")) {
            return readXmlDocument(file, extractAttachments);
        }
        String title = file.getFileName().toString().replaceFirst("\\.(xwiki|wiki)$", "");
        return new Page(title, Files.readString(file, StandardCharsets.UTF_8), "xwiki/2.1", "",
                file.toAbsolutePath().getParent(), List.of());
    }

    static void checkSize(Path file) throws IOException {
        if (Files.size(file) > MAX_FILE_BYTES) {
            throw new IOException("file is larger than " + (MAX_FILE_BYTES / (1024 * 1024)) + " MB");
        }
    }

    static boolean looksLikeXWikiDocument(Path file) {
        try (InputStream input = Files.newInputStream(file)) {
            byte[] head = input.readNBytes(2048);
            return new String(head, StandardCharsets.UTF_8).contains("<xwikidoc");
        } catch (IOException unreadable) {
            return false;
        }
    }

    static Page readXmlDocument(Path file) throws IOException {
        return readXmlDocument(file, true);
    }

    static Page readXmlDocument(Path file, boolean extractAttachments) throws IOException {
        Document document;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            document = factory.newDocumentBuilder().parse(file.toFile());
        } catch (Exception invalid) {
            throw new IOException("not a valid XML document: " + invalid.getMessage(), invalid);
        }
        Element root = document.getDocumentElement();
        if (root == null || !"xwikidoc".equals(root.getTagName())) {
            throw new IOException("not an XWiki document export");
        }
        String title = childText(root, "title");
        if (title.isEmpty()) title = file.getFileName().toString().replaceFirst("\\.xml$", "");
        String syntax = childText(root, "syntaxId");
        if (syntax.isEmpty()) syntax = childText(root, "syntax");

        Path directory = file.toAbsolutePath().getParent();
        List<Path> attachments = new ArrayList<>();
        int index = 0;
        for (Element attachment : extractAttachments ? childElements(root, "attachment") : List.<Element>of()) {
            index++;
            String name = safeName(childText(attachment, "filename"), index);
            byte[] bytes;
            try {
                bytes = Base64.getMimeDecoder().decode(childText(attachment, "content"));
            } catch (IllegalArgumentException corrupted) {
                continue;
            }
            if (bytes.length > MAX_FILE_BYTES) continue;
            if (attachments.isEmpty()) {
                directory = Files.createTempDirectory("xwiki-attachments-");
                directory.toFile().deleteOnExit();
            }
            Path target = directory.resolve(name);
            if (Files.exists(target)) target = directory.resolve(index + "-" + name);
            Files.write(target, bytes);
            target.toFile().deleteOnExit();
            attachments.add(target);
        }
        return new Page(title, childText(root, "content"), syntax, childText(root, "web").trim(), directory,
                List.copyOf(attachments));
    }

    /** A file name taken from an attachment, without any folder part, so it cannot escape the temporary folder. */
    static String safeName(String name, int index) {
        String base = name == null ? "" : name.trim();
        base = base.substring(Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\')) + 1);
        if (base.isEmpty() || base.equals(".") || base.equals("..")) return "attachment-" + index;
        return base;
    }

    private static boolean isHidden(Path path) {
        Path name = path.getFileName();
        return name != null && name.toString().startsWith(".");
    }

    private static boolean hasExtension(String name, Set<String> extensions) {
        for (String extension : extensions) {
            if (name.endsWith(extension)) return true;
        }
        return false;
    }

    private static List<Element> childElements(Element parent, String tag) {
        List<Element> found = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && tag.equals(element.getTagName())) found.add(element);
        }
        return found;
    }

    /** Text of the first direct child with this tag; direct children only, so attachment content is never mixed in. */
    private static String childText(Element parent, String tag) {
        List<Element> found = childElements(parent, tag);
        return found.isEmpty() ? "" : found.get(0).getTextContent();
    }
}
