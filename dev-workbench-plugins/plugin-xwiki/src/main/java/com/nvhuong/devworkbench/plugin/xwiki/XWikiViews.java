package com.nvhuong.devworkbench.plugin.xwiki;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Loads a file of the XWiki folder and builds the Swing component that shows it. */
final class XWikiViews {

    /**
     * A loaded file, ready to be turned into a component (on the EDT) as often as needed. For pages {@code html} is a
     * complete XHTML document whose relative links and images resolve against {@code baseDir}.
     */
    record Shown(String title, Path file, XWikiFiles.Kind kind, String html, Path baseDir, BufferedImage image,
                 String text, long size, List<Path> attachments) {
    }

    private XWikiViews() {
    }

    /** Reads the file on a worker thread. Files that cannot be shown as image or text fall back to BINARY. */
    static Shown load(Path file) throws IOException {
        XWikiFiles.Kind kind = XWikiFiles.kindOf(file);
        String name = file.getFileName().toString();
        long size = Files.size(file);
        switch (kind) {
            case PAGE -> {
                XWikiFiles.Page page = XWikiFiles.read(file);
                return new Shown(page.title(), file, kind, pageHtml(page), page.directory(), null, null, size,
                        page.attachments());
            }
            case IMAGE -> {
                XWikiFiles.checkSize(file);
                BufferedImage image = name.toLowerCase(Locale.ROOT).endsWith(".svg")
                        ? XWikiSvg.read(file.toUri().toString())
                        : ImageIO.read(file.toFile());
                if (image != null) return new Shown(name, file, kind, null, null, image, null, size, List.of());
            }
            case TEXT -> {
                XWikiFiles.checkSize(file);
                try {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    return new Shown(name, file, kind, null, null, null, text, size, List.of());
                } catch (MalformedInputException notText) {
                    // not UTF-8 text: shown as an external file below
                }
            }
            default -> {
                // PDF and other files are opened with the system application
            }
        }
        XWikiFiles.Kind fallback = kind == XWikiFiles.Kind.PDF ? kind : XWikiFiles.Kind.BINARY;
        return new Shown(name, file, fallback, null, null, null, null, size, List.of());
    }

    /** The page rendered by XWiki Rendering, or its source with a note when it cannot be rendered. */
    static String pageHtml(XWikiFiles.Page page) {
        String location = page.location().isBlank() ? "" : String.join(" / ", page.location().split("\\."));
        if (!page.syntax().isBlank() && !XWikiRendering.canParse(page.syntax())) {
            return XWikiHtml.sourcePage(page.title(), XWikiI18n.t("not_xwiki", page.syntax()), page.source());
        }
        try {
            return XWikiHtml.page(page.title(), location, XWikiRendering.toXhtml(page.source(), page.syntax()));
        } catch (Exception | LinkageError failure) {
            return XWikiHtml.sourcePage(page.title(), XWikiI18n.t("render_failed", String.valueOf(failure.getMessage())),
                    page.source());
        }
    }

    /** The component that shows a loaded file. Links in pages that leave the page go to {@code onLink}. */
    static JComponent component(Shown shown, Consumer<String> onLink) {
        switch (shown.kind()) {
            case PAGE -> {
                return new XWikiBrowser(shown.html(), shown.baseDir(), onLink);
            }
            case IMAGE -> {
                JLabel label = new JLabel(new ImageIcon(shown.image()));
                label.setHorizontalAlignment(SwingConstants.CENTER);
                return new JScrollPane(label);
            }
            case TEXT -> {
                JTextArea area = new JTextArea(shown.text());
                area.setEditable(false);
                area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
                area.setCaretPosition(0);
                return new JScrollPane(area);
            }
            default -> {
                return externalFile(shown);
            }
        }
    }

    /** A message in place of a file, styled like the wiki. */
    static JComponent message(String text) {
        return new XWikiBrowser(XWikiHtml.message(text), null, null);
    }

    private static JComponent externalFile(Shown shown) {
        JLabel info = new JLabel(XWikiI18n.t("binary_hint", shown.file().getFileName().toString(),
                String.valueOf(Math.max(1, (shown.size() + 1023) / 1024))));
        info.setAlignmentX(Component.CENTER_ALIGNMENT);
        JButton open = new JButton(XWikiI18n.t("open_external"));
        open.setAlignmentX(Component.CENTER_ALIGNMENT);
        open.addActionListener(event -> {
            try {
                openExternal(shown.file());
            } catch (IOException | RuntimeException failure) {
                JOptionPane.showMessageDialog(open, XWikiI18n.t("open_failed", failure.getMessage()));
            }
        });
        Box column = Box.createVerticalBox();
        column.add(Box.createVerticalGlue());
        column.add(info);
        column.add(Box.createVerticalStrut(12));
        column.add(open);
        column.add(Box.createVerticalGlue());
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.add(column);
        return wrapper;
    }

    static void openExternal(Path file) throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            throw new IOException("this system cannot open files");
        }
        Desktop.getDesktop().open(file.toFile());
    }

    static void browse(String uri) throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            throw new IOException("this system cannot open a browser");
        }
        try {
            Desktop.getDesktop().browse(java.net.URI.create(uri));
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid.getMessage(), invalid);
        }
    }
}
