package com.nvhuong.devworkbench.plugin.xwiki;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.event.HyperlinkEvent;
import javax.swing.event.HyperlinkListener;
import javax.swing.text.html.HTMLEditorKit;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Loads a file of the XWiki folder and builds the Swing component that shows it. */
final class XWikiViews {

    /** A loaded file, ready to be turned into a component (on the EDT) as often as needed. */
    record Shown(String title, Path file, XWikiFiles.Kind kind, String html, BufferedImage image, String text,
                 long size, List<Path> attachments) {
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
                String html = page.isXWiki()
                        ? XWikiRenderer.render(page.source(), page.directory())
                        : XWikiRenderer.document("<p class=\"macro\">"
                        + XWikiRenderer.escape(XWikiI18n.t("not_xwiki", page.syntax())) + "</p><pre class=\"code\"><code>"
                        + XWikiRenderer.escape(page.source()) + "</code></pre>");
                return new Shown(page.title(), file, kind, html, null, null, size, page.attachments());
            }
            case IMAGE -> {
                XWikiFiles.checkSize(file);
                BufferedImage image = ImageIO.read(file.toFile());
                if (image != null) return new Shown(name, file, kind, null, image, null, size, List.of());
            }
            case TEXT -> {
                XWikiFiles.checkSize(file);
                try {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    return new Shown(name, file, kind, null, null, text, size, List.of());
                } catch (MalformedInputException notText) {
                    // not UTF-8 text: shown as an external file below
                }
            }
            default -> {
                // PDF and other files are opened with the system application
            }
        }
        XWikiFiles.Kind fallback = kind == XWikiFiles.Kind.PDF ? kind : XWikiFiles.Kind.BINARY;
        return new Shown(name, file, fallback, null, null, null, size, List.of());
    }

    /** The component that shows a loaded file. Links in pages open in the browser. */
    static JComponent component(Shown shown) {
        switch (shown.kind()) {
            case PAGE -> {
                JEditorPane pane = htmlPane();
                pane.addHyperlinkListener(links());
                pane.setText(shown.html());
                pane.setCaretPosition(0);
                return new JScrollPane(pane);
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

    /** A message in place of a file, with the text rendered like a page. */
    static JComponent message(String text) {
        JEditorPane pane = htmlPane();
        pane.setText(XWikiRenderer.document("<p class=\"macro\">" + XWikiRenderer.escape(text) + "</p>"));
        return new JScrollPane(pane);
    }

    static JEditorPane htmlPane() {
        JEditorPane pane = new JEditorPane();
        pane.setEditable(false);
        pane.setEditorKit(new HTMLEditorKit());
        pane.setContentType("text/html");
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        return pane;
    }

    static HyperlinkListener links() {
        return event -> {
            if (event.getEventType() != HyperlinkEvent.EventType.ACTIVATED || event.getURL() == null) return;
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new URI(event.getURL().toString()));
                }
            } catch (Exception ignored) {
                // the link cannot be opened on this system
            }
        };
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

    private static void openExternal(Path file) throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            throw new IOException("this system cannot open files");
        }
        Desktop.getDesktop().open(file.toFile());
    }
}
