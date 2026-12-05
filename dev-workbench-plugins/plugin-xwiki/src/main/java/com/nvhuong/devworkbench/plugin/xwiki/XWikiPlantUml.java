package com.nvhuong.devworkbench.plugin.xwiki;

import net.sourceforge.plantuml.FileFormat;
import net.sourceforge.plantuml.FileFormatOption;
import net.sourceforge.plantuml.SourceStringReader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Draws PlantUML diagrams on this computer, like the PlantUML macro of the wiki, without sending the diagram to a
 * server. Images are cached in a temporary folder by content. Without Graphviz the Smetana layout that ships with
 * PlantUML is used, so class, component and activity diagrams still render.
 */
final class XWikiPlantUml {

    private static final List<String> DOT_LOCATIONS = List.of("/opt/homebrew/bin/dot",
            "/opt/homebrew/opt/graphviz/bin/dot", "/usr/local/bin/dot", "/opt/local/bin/dot", "/usr/bin/dot",
            "C:\\Program Files\\Graphviz\\bin\\dot.exe", "C:\\Program Files (x86)\\Graphviz\\bin\\dot.exe");

    private static volatile Path cacheFolder;
    private static volatile Boolean graphviz;

    static {
        // Large sequence diagrams are cut at 4096 pixels by default; wikis usually raise that limit.
        if (System.getProperty("PLANTUML_LIMIT_SIZE") == null && System.getenv("PLANTUML_LIMIT_SIZE") == null) {
            System.setProperty("PLANTUML_LIMIT_SIZE", "16384");
        }
        // Diagrams may come from any wiki export: allow web includes, not local files.
        if (System.getProperty("PLANTUML_SECURITY_PROFILE") == null
                && System.getenv("PLANTUML_SECURITY_PROFILE") == null) {
            System.setProperty("PLANTUML_SECURITY_PROFILE", "INTERNET");
        }
    }

    private XWikiPlantUml() {
    }

    /** A PNG image of the diagram; PlantUML draws syntax errors into the image like on the wiki. */
    static Path png(String content) throws IOException {
        return png(content, !hasGraphviz());
    }

    /** As {@link #png(String)}, choosing the Smetana layout explicitly. */
    static Path png(String content, boolean smetana) throws IOException {
        return draw(content, smetana, FileFormat.PNG, ".png");
    }

    /** An SVG image of the diagram, used for PDF so that it stays sharp when printed. */
    static Path svg(String content) throws IOException {
        return draw(content, !hasGraphviz(), FileFormat.SVG, ".svg");
    }

    private static Path draw(String content, boolean smetana, FileFormat format, String extension) throws IOException {
        String source = source(content, smetana);
        Path target = cache().resolve(hash(source) + extension);
        if (Files.isRegularFile(target)) return target;
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(XWikiPlantUml.class.getClassLoader());
        try {
            ByteArrayOutputStream image = new ByteArrayOutputStream();
            new SourceStringReader(source, StandardCharsets.UTF_8).outputImage(image, new FileFormatOption(format));
            if (image.size() == 0) throw new IOException("PlantUML produced no image");
            Path temporary = Files.createTempFile(cache(), "diagram-", ".tmp");
            Files.write(temporary, image.toByteArray());
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            target.toFile().deleteOnExit();
            return target;
        } catch (RuntimeException | LinkageError failure) {
            throw new IOException("PlantUML failed: " + failure.getMessage(), failure);
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    /**
     * The diagram source as PlantUML expects it: wrapped in {@code @startuml}/{@code @enduml} when the page leaves
     * them out (the wiki macro does the same), and switched to the Smetana layout when Graphviz is missing.
     */
    static String source(String content, boolean smetana) {
        String text = content == null ? "" : content.strip();
        if (!text.startsWith("@start")) text = "@startuml\n" + text + "\n@enduml";
        if (!smetana || text.contains("!pragma layout")) return text;
        int lineEnd = text.indexOf('\n');
        return lineEnd < 0 ? text : text.substring(0, lineEnd + 1) + "!pragma layout smetana\n" + text.substring(lineEnd + 1);
    }

    /** True when the Graphviz dot program is installed where PlantUML looks for it. */
    static boolean hasGraphviz() {
        Boolean known = graphviz;
        if (known != null) return known;
        boolean found = false;
        for (String configured : new String[]{System.getProperty("GRAPHVIZ_DOT"), System.getenv("GRAPHVIZ_DOT")}) {
            if (configured != null && new File(configured).canExecute()) found = true;
        }
        for (String location : DOT_LOCATIONS) {
            if (new File(location).canExecute()) found = true;
        }
        String path = System.getenv("PATH");
        if (!found && path != null) {
            boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
            for (String folder : path.split(File.pathSeparator)) {
                if (new File(folder, windows ? "dot.exe" : "dot").canExecute()) found = true;
            }
        }
        graphviz = found;
        return found;
    }

    private static Path cache() throws IOException {
        Path folder = cacheFolder;
        if (folder == null) {
            synchronized (XWikiPlantUml.class) {
                folder = cacheFolder;
                if (folder == null) {
                    folder = Files.createTempDirectory("xwiki-plantuml-");
                    folder.toFile().deleteOnExit();
                    cacheFolder = folder;
                }
            }
        }
        return folder;
    }

    private static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            return Integer.toHexString(text.hashCode());
        }
    }
}
