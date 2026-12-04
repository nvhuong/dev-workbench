package com.nvhuong.devworkbench.plugin.xwiki;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Finds XWiki pages in a folder and reads their source. Plain pages use the extensions .xwiki and .wiki; XML
 * exports (xwikidoc, as found in XAR packages) are read through their content and syntax elements.
 */
final class XWikiFiles {
    static final int MAX_FILES = 5000;
    static final int MAX_DEPTH = 8;
    static final long MAX_FILE_BYTES = 4L * 1024 * 1024;

    /** A page ready to display. */
    record Page(String title, String source, String syntax, Path directory) {
        boolean isXWiki() {
            return syntax.isEmpty() || syntax.toLowerCase(Locale.ROOT).startsWith("xwiki");
        }
    }

    private XWikiFiles() {
    }

    /** Relative paths of the pages below {@code root}, sorted; the list is capped at {@link #MAX_FILES}. */
    static List<Path> listPages(Path root) throws IOException {
        if (root == null || !Files.isDirectory(root)) return List.of();
        List<Path> pages = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root, MAX_DEPTH, FileVisitOption.FOLLOW_LINKS)) {
            walk.filter(Files::isRegularFile)
                    .filter(XWikiFiles::isPageCandidate)
                    .sorted()
                    .limit(MAX_FILES)
                    .forEach(file -> pages.add(root.relativize(file)));
        }
        return pages;
    }

    static boolean isPageCandidate(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".xwiki") || name.endsWith(".wiki")) return true;
        return name.endsWith(".xml") && looksLikeXWikiDocument(file);
    }

    static Page read(Path file) throws IOException {
        if (Files.size(file) > MAX_FILE_BYTES) {
            throw new IOException("file is larger than " + (MAX_FILE_BYTES / (1024 * 1024)) + " MB");
        }
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        Path directory = file.toAbsolutePath().getParent();
        if (name.endsWith(".xml")) {
            return readXmlDocument(file, directory);
        }
        String title = file.getFileName().toString().replaceFirst("\\.(xwiki|wiki)$", "");
        return new Page(title, Files.readString(file, StandardCharsets.UTF_8), "xwiki/2.1", directory);
    }

    static boolean looksLikeXWikiDocument(Path file) {
        try (InputStream input = Files.newInputStream(file)) {
            byte[] head = input.readNBytes(2048);
            return new String(head, StandardCharsets.UTF_8).contains("<xwikidoc");
        } catch (IOException unreadable) {
            return false;
        }
    }

    static Page readXmlDocument(Path file, Path directory) throws IOException {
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
        String title = text(root, "title");
        if (title.isEmpty()) title = file.getFileName().toString().replaceFirst("\\.xml$", "");
        String syntax = text(root, "syntaxId");
        if (syntax.isEmpty()) syntax = text(root, "syntax");
        return new Page(title, text(root, "content"), syntax, directory);
    }

    private static String text(Element root, String tag) {
        NodeList nodes = root.getElementsByTagName(tag);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent();
    }
}
