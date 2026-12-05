package com.nvhuong.devworkbench.plugin.xwiki;

import com.nvhuong.devworkbench.plugin.api.McpToolContribution;
import com.nvhuong.devworkbench.plugin.api.PluginStorage;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

public class XWikiMcpToolsTest {

    @Test
    public void toolsAreReadOnlyAndNamedForThePlugin() {
        List<McpToolContribution> tools = new XWikiMcpTools(PluginStorage.noop()).tools();
        assertEquals(tools.stream().map(McpToolContribution::name).toList(),
                List.of("xwiki_list_files", "xwiki_search", "xwiki_read_page"));
        assertTrue(tools.stream().allMatch(McpToolContribution::readOnly));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void listFilesUsesTheFolderLastOpenedInTheViewer() throws Exception {
        Path folder = sampleFolder();
        XWikiMcpTools tools = new XWikiMcpTools(storageWith(folder));

        Map<String, Object> all = tools.listFiles(Map.of());
        List<Map<String, Object>> files = (List<Map<String, Object>>) all.get("files");
        assertEquals(files.stream().map(file -> file.get("path")).toList(),
                List.of("Home.xwiki", "notes.txt", "xar/Setup.xml"));
        assertEquals(files.get(0).get("kind"), "page");

        Map<String, Object> pages = tools.listFiles(Map.of("kind", "page", "filter", "xar"));
        assertEquals(((List<?>) pages.get("files")).size(), 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void searchFindsPagesContainingEveryWord() throws Exception {
        Path folder = sampleFolder();
        XWikiMcpTools tools = new XWikiMcpTools(PluginStorage.noop());

        Map<String, Object> found = tools.search(Map.of("folder", folder.toString(), "query", "otp service"));
        List<Map<String, Object>> results = (List<Map<String, Object>>) found.get("results");
        assertEquals(results.size(), 1);
        assertEquals(results.get(0).get("path"), "xar/Setup.xml");
        assertEquals(results.get(0).get("title"), "Cài đặt");
        assertTrue(((List<String>) results.get(0).get("snippets")).get(0).contains("OTP"));
        assertEquals(found.get("matched"), 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void readPageAsMarkdownSourceOrAttachment() throws Exception {
        Path folder = sampleFolder();
        XWikiMcpTools tools = new XWikiMcpTools(PluginStorage.noop());
        String dir = folder.toString();

        Map<String, Object> page = tools.readPage(Map.of("folder", dir, "path", "xar/Setup.xml"));
        assertEquals(page.get("title"), "Cài đặt");
        assertEquals(page.get("space"), "Docs");
        String content = (String) page.get("content");
        assertTrue(content.startsWith("# Cài đặt\n\n"), content);
        assertTrue(content.contains("> **Info:** Kiểm tra OTP qua confirmation-service."), content);
        List<Map<String, Object>> attachments = (List<Map<String, Object>>) page.get("attachments");
        assertEquals(attachments.get(0).get("name"), "readme.txt");

        Map<String, Object> source = tools.readPage(Map.of("folder", dir, "path", "xar/Setup.xml", "format", "source"));
        assertTrue(((String) source.get("content")).startsWith("{{info}}"));

        Map<String, Object> attachment = tools.readPage(Map.of("folder", dir, "path", "xar/Setup.xml",
                "attachment", "readme.txt"));
        assertEquals(attachment.get("content"), "attached text");
    }

    @Test
    public void longContentIsPaged() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-mcp-long");
        Files.writeString(folder.resolve("notes.txt"), "x".repeat(2500));
        XWikiMcpTools tools = new XWikiMcpTools(PluginStorage.noop());

        Map<String, Object> first = tools.readPage(Map.of("folder", folder.toString(), "path", "notes.txt",
                "maxChars", 1000));
        assertEquals(((String) first.get("content")).length(), 1000);
        assertEquals(first.get("truncated"), true);
        assertEquals(first.get("nextOffset"), 1000);
        Map<String, Object> last = tools.readPage(Map.of("folder", folder.toString(), "path", "notes.txt",
                "maxChars", 1000, "offset", 2000));
        assertEquals(((String) last.get("content")).length(), 500);
        assertEquals(last.get("truncated"), false);
    }

    @Test
    public void pathsOutsideTheFolderAndMissingFoldersAreRefused() throws Exception {
        Path folder = sampleFolder();
        XWikiMcpTools tools = new XWikiMcpTools(PluginStorage.noop());
        expectThrows(IllegalArgumentException.class,
                () -> tools.readPage(Map.of("folder", folder.toString(), "path", "../outside.txt")));
        expectThrows(IllegalArgumentException.class, () -> tools.listFiles(Map.of()));
        expectThrows(IllegalArgumentException.class,
                () -> tools.listFiles(Map.of("folder", folder.resolve("missing").toString())));
    }

    private static Path sampleFolder() throws Exception {
        Path folder = Files.createTempDirectory("xwiki-mcp");
        Files.writeString(folder.resolve("Home.xwiki"), "= Home =\n\nWelcome.");
        Files.writeString(folder.resolve("notes.txt"), "plain notes");
        Files.writeString(folder.resolve(".hidden"), "x");
        Files.createDirectories(folder.resolve("xar"));
        String attachment = Base64.getEncoder().encodeToString("attached text".getBytes());
        Files.writeString(folder.resolve("xar/Setup.xml"), "<xwikidoc><web>Docs</web><title>Cài đặt</title>"
                + "<syntaxId>xwiki/2.1</syntaxId><content>{{info}}Kiểm tra OTP qua confirmation-service.{{/info}}"
                + "</content><attachment><filename>readme.txt</filename><content>" + attachment
                + "</content></attachment></xwikidoc>");
        return folder;
    }

    private static PluginStorage storageWith(Path folder) {
        return new PluginStorage() {
            @Override
            public Optional<String> readString(String relativePath) {
                return XWikiFiles.LAST_FOLDER_FILE.equals(relativePath) ? Optional.of(folder.toString()) : Optional.empty();
            }

            @Override
            public void writeString(String relativePath, String content) {
            }

            @Override
            public void delete(String relativePath) {
            }

            @Override
            public Path dataDirectory() {
                return folder;
            }
        };
    }
}
