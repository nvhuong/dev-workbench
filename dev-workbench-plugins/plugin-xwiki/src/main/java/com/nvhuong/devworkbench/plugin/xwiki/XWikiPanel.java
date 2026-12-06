package com.nvhuong.devworkbench.plugin.xwiki;

import com.formdev.flatlaf.util.SystemFileChooser;
import com.nvhuong.devworkbench.plugin.api.PluginStorage;
import com.nvhuong.devworkbench.util.FileChooserUtil;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Toolbox panel: pick a folder, choose any file in it. XWiki pages are rendered by the XWiki Rendering engine and
 * shown with the wiki's styles; images are shown inline, text as text, and other files open with the system
 * application. Attachments of an XWiki XML export are listed next to the page, and links between pages of the
 * folder open the linked page.
 */
final class XWikiPanel extends JPanel {
    private static final Pattern URI_SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*:.*");

    private final PluginStorage storage;
    private final DefaultListModel<Path> listModel = new DefaultListModel<>();
    private final JList<Path> fileList = new JList<>(listModel);
    private final JTextField filterField = new JTextField();
    private final JLabel folderLabel = new JLabel();
    private final JLabel statusLabel = new JLabel(" ");
    private final JButton fullScreenButton = new JButton();
    private final JButton browserButton = new JButton();
    private final JButton pdfButton = new JButton();
    private final JPanel attachmentRow = new JPanel(new BorderLayout(6, 0));
    private final JComboBox<Path> attachmentBox = new JComboBox<>();
    private final JPanel viewHolder = new JPanel(new BorderLayout());

    private List<Path> allFiles = List.of();
    private Path folder;
    private XWikiViews.Shown current;
    private boolean updatingAttachments;
    private int loadSerial;
    private XWikiFullScreen fullScreen;

    XWikiPanel(PluginStorage storage) {
        this.storage = storage == null ? PluginStorage.noop() : storage;
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JButton chooseButton = new JButton(XWikiI18n.t("choose_folder"));
        chooseButton.addActionListener(event -> chooseFolder());
        JButton refreshButton = new JButton(XWikiI18n.t("refresh"));
        refreshButton.addActionListener(event -> loadFolder(folder));
        fullScreenButton.setText(XWikiI18n.t("fullscreen"));
        fullScreenButton.setEnabled(false);
        fullScreenButton.addActionListener(event -> openFullScreen());
        browserButton.setText(XWikiI18n.t("open_browser"));
        browserButton.setEnabled(false);
        browserButton.addActionListener(event -> openInBrowser());
        pdfButton.setText(XWikiI18n.t("save_pdf"));
        pdfButton.setEnabled(false);
        pdfButton.addActionListener(event -> savePdf());

        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.add(chooseButton);
        buttons.add(refreshButton);
        buttons.add(fullScreenButton);
        buttons.add(browserButton);
        buttons.add(pdfButton);
        toolbar.add(buttons, BorderLayout.WEST);
        folderLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        toolbar.add(folderLabel, BorderLayout.CENTER);
        add(toolbar, BorderLayout.NORTH);

        fileList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        fileList.setCellRenderer(new FileCellRenderer());
        fileList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) showSelected();
        });
        filterField.setToolTipText(XWikiI18n.t("filter"));
        filterField.putClientProperty("JTextField.placeholderText", XWikiI18n.t("filter"));
        filterField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent event) { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent event) { applyFilter(); }
        });
        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.add(filterField, BorderLayout.NORTH);
        left.add(new JScrollPane(fileList), BorderLayout.CENTER);
        left.setPreferredSize(new Dimension(280, 0));

        attachmentBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                Component cell = super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof Path file && cell instanceof JLabel label) {
                    label.setText(String.valueOf(file.getFileName()));
                }
                return cell;
            }
        });
        attachmentBox.addActionListener(event -> {
            Path selected = (Path) attachmentBox.getSelectedItem();
            if (!updatingAttachments && selected != null && (current == null || !selected.equals(current.file()))) {
                show(selected, false);
            }
        });
        attachmentRow.add(new JLabel(XWikiI18n.t("attachments")), BorderLayout.WEST);
        attachmentRow.add(attachmentBox, BorderLayout.CENTER);
        attachmentRow.setVisible(false);

        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.add(attachmentRow, BorderLayout.NORTH);
        right.add(viewHolder, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setDividerLocation(280);
        add(split, BorderLayout.CENTER);
        statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        add(statusLabel, BorderLayout.SOUTH);

        showMessage(XWikiI18n.t("no_folder"));
        XWikiRendering.warmUp();
        restoreLastFolder();
    }

    /** Shows .xwiki pages in the normal text color and every other file in gray. */
    static final class FileCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            Component cell = super.getListCellRendererComponent(list, value, index, selected, focused);
            if (value instanceof Path file && !selected && !XWikiFiles.isXWikiFile(file)) {
                Color gray = UIManager.getColor("Label.disabledForeground");
                cell.setForeground(gray == null ? Color.GRAY : gray);
            }
            return cell;
        }
    }

    private void restoreLastFolder() {
        try {
            Optional<String> saved = storage.readString(XWikiFiles.LAST_FOLDER_FILE);
            if (saved.isPresent() && !saved.get().isBlank()) {
                Path path = Path.of(saved.get().trim());
                if (Files.isDirectory(path)) loadFolder(path);
            }
        } catch (IOException | RuntimeException ignored) {
            // no saved folder yet
        }
    }

    private void chooseFolder() {
        Optional<java.io.File> selected = FileChooserUtil.showOpenDirectory(this, "xwiki.folder",
                XWikiI18n.t("choose_folder_title"));
        selected.ifPresent(file -> loadFolder(file.toPath()));
    }

    private void loadFolder(Path path) {
        if (path == null) return;
        folder = path;
        folderLabel.setText(path.toString());
        statusLabel.setText(" ");
        new SwingWorker<List<Path>, Void>() {
            @Override
            protected List<Path> doInBackground() throws Exception {
                return XWikiFiles.listFiles(path);
            }

            @Override
            protected void done() {
                try {
                    allFiles = XWikiFiles.xwikiFirst(get());
                    applyFilter();
                    try {
                        storage.writeString(XWikiFiles.LAST_FOLDER_FILE, path.toString());
                    } catch (IOException ignored) {
                        // remembering the folder is optional
                    }
                    if (allFiles.isEmpty()) {
                        showMessage(XWikiI18n.t("no_pages"));
                    } else {
                        statusLabel.setText(XWikiI18n.t("count", allFiles.size())
                                + (allFiles.size() >= XWikiFiles.MAX_FILES
                                ? "  " + XWikiI18n.t("truncated", XWikiFiles.MAX_FILES) : ""));
                        fileList.setSelectedIndex(0);
                    }
                } catch (Exception failure) {
                    showMessage(XWikiI18n.t("read_failed", failure.getMessage()));
                }
            }
        }.execute();
    }

    private void applyFilter() {
        String needle = filterField.getText().trim().toLowerCase(Locale.ROOT);
        listModel.clear();
        for (Path file : allFiles) {
            if (needle.isEmpty() || file.toString().toLowerCase(Locale.ROOT).contains(needle)) {
                listModel.addElement(file);
            }
        }
    }

    private void showSelected() {
        Path relative = fileList.getSelectedValue();
        if (relative == null || folder == null) return;
        show(folder.resolve(relative), true);
    }

    /**
     * Loads and shows a file. {@code fromList} is true when the file was picked in the folder list; then the
     * attachments of a page are offered in the attachment row. Picking an attachment keeps that row as it is.
     */
    private void show(Path file, boolean fromList) {
        int serial = ++loadSerial;
        statusLabel.setText(XWikiI18n.t("loading", file.getFileName()));
        new SwingWorker<XWikiViews.Shown, Void>() {
            @Override
            protected XWikiViews.Shown doInBackground() throws Exception {
                return XWikiViews.load(file);
            }

            @Override
            protected void done() {
                if (serial != loadSerial) return;
                try {
                    XWikiViews.Shown shown = get();
                    current = shown;
                    setView(XWikiViews.component(shown, XWikiPanel.this::openLink));
                    fullScreenButton.setEnabled(true);
                    browserButton.setEnabled(shown.kind() == XWikiFiles.Kind.PAGE);
                    pdfButton.setEnabled(shown.kind() == XWikiFiles.Kind.PAGE);
                    statusLabel.setText(displayName(shown.file()));
                    if (fromList) updateAttachments(shown);
                    if (fullScreen != null && fullScreen.isOpen()) fillFullScreen();
                } catch (Exception failure) {
                    current = null;
                    fullScreenButton.setEnabled(false);
                    browserButton.setEnabled(false);
                    pdfButton.setEnabled(false);
                    showMessage(XWikiI18n.t("read_failed", failure.getCause() == null ? failure.getMessage()
                            : failure.getCause().getMessage()));
                }
            }
        }.execute();
    }

    private void updateAttachments(XWikiViews.Shown shown) {
        List<Path> items = new ArrayList<>();
        if (shown.kind() == XWikiFiles.Kind.PAGE && !shown.attachments().isEmpty()) {
            items.add(shown.file());
            items.addAll(shown.attachments());
        }
        updatingAttachments = true;
        try {
            attachmentBox.removeAllItems();
            items.forEach(attachmentBox::addItem);
            if (!items.isEmpty()) attachmentBox.setSelectedItem(shown.file());
        } finally {
            updatingAttachments = false;
        }
        attachmentRow.setVisible(!items.isEmpty());
        attachmentRow.revalidate();
    }

    /**
     * Follows a link clicked in a page: web links open in the browser, links to files of the folder or to
     * attachments open in the viewer, and wiki page references open the matching page of the folder.
     */
    void openLink(String href) {
        String link = href.trim();
        String lower = link.toLowerCase(Locale.ROOT);
        try {
            if (lower.startsWith("file:")) {
                openPath(Path.of(URI.create(link)));
                return;
            }
            if (URI_SCHEME.matcher(link).matches() && !lower.startsWith("doc:") && !lower.startsWith("page:")
                    && !lower.startsWith("space:") && !lower.startsWith("attach:")) {
                XWikiViews.browse(link);
                return;
            }
            Optional<Path> target = findTarget(link);
            if (target.isPresent()) {
                openPath(target.get());
            } else {
                statusLabel.setText(XWikiI18n.t("link_not_found", link));
            }
        } catch (IOException | RuntimeException failure) {
            statusLabel.setText(XWikiI18n.t("open_failed", failure.getMessage()));
        }
    }

    private void openPath(Path file) {
        if (folder != null && file.toAbsolutePath().normalize().startsWith(folder.toAbsolutePath().normalize())) {
            Path relative = folder.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize());
            if (!listModel.contains(relative) && allFiles.contains(relative)) filterField.setText("");
            if (listModel.contains(relative)) {
                fileList.setSelectedValue(relative, true);
                return;
            }
        }
        if (Files.isRegularFile(file)) show(file, false);
    }

    /** The file a relative link or a wiki reference points to, if it is in the folder or the page attachments. */
    Optional<Path> findTarget(String link) {
        String reference = URLDecoder.decode(link.replaceAll("[?#].*$", ""), StandardCharsets.UTF_8);
        if (reference.isBlank()) return Optional.empty();
        String bare = reference.replaceFirst("^(?i)(doc|page|space|attach):", "");

        if (current != null && current.baseDir() != null) {
            Path near = current.baseDir().resolve(bare).normalize();
            if (near.startsWith(current.baseDir()) && Files.isRegularFile(near)) return Optional.of(near);
        }
        for (int i = 0; i < attachmentBox.getItemCount(); i++) {
            Path attachment = attachmentBox.getItemAt(i);
            String name = String.valueOf(attachment.getFileName());
            if (name.equals(bare) || bare.endsWith("@" + name)) return Optional.of(attachment);
        }
        if (folder == null) return Optional.empty();
        String asPath = bare.replace('\\', '/');
        for (Path file : allFiles) {
            if (slashes(file).equals(asPath)) return Optional.of(folder.resolve(file));
        }
        return XWikiFiles.findPage(allFiles, bare).map(folder::resolve);
    }

    private static String slashes(Path file) {
        return file.toString().replace('\\', '/');
    }

    private String displayName(Path file) {
        if (folder != null && file.startsWith(folder)) return folder.relativize(file).toString();
        return String.valueOf(file.getFileName());
    }

    /** Opens the rendered page in the system browser as a stand-alone HTML file with its images embedded. */
    private void openInBrowser() {
        if (current == null || current.kind() != XWikiFiles.Kind.PAGE) return;
        try {
            Path file = XWikiExport.write(current.html(), current.baseDir(), current.title(),
                    XWikiMcpTools.exportFolder(storage));
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                XWikiViews.browse(file.toUri().toString());
            } else {
                XWikiBrowserLauncher.open(file, "default");
            }
            statusLabel.setText(file.toString());
        } catch (IOException | RuntimeException failure) {
            statusLabel.setText(XWikiI18n.t("open_failed", failure.getMessage()));
        }
    }

    /** Asks where to save the current page as PDF, then writes it in the background. */
    private void savePdf() {
        if (current == null || current.kind() != XWikiFiles.Kind.PAGE) return;
        SystemFileChooser chooser = FileChooserUtil.createSaveFileChooser("xwiki.pdf", XWikiI18n.t("save_pdf_title"));
        chooser.setFileFilter(FileChooserUtil.extensionFilter("PDF", "pdf"));
        chooser.setSelectedFile(new File(XWikiExport.fileName(current.title()) + ".pdf"));
        Optional<File> chosen = FileChooserUtil.selectedFile(chooser.showSaveDialog(this), chooser);
        if (chosen.isEmpty()) return;
        String name = chosen.get().getName();
        Path target = name.toLowerCase(Locale.ROOT).endsWith(".pdf") ? chosen.get().toPath()
                : chosen.get().toPath().resolveSibling(name + ".pdf");
        Path source = current.file();
        pdfButton.setEnabled(false);
        statusLabel.setText(XWikiI18n.t("pdf_saving", target.getFileName()));
        new SwingWorker<Path, Void>() {
            @Override
            protected Path doInBackground() throws Exception {
                XWikiFiles.Page page = XWikiFiles.read(source);
                XWikiPdf.write(XWikiHtml.renderPrintPage(page), page.directory(), target);
                return target;
            }

            @Override
            protected void done() {
                pdfButton.setEnabled(current != null && current.kind() == XWikiFiles.Kind.PAGE);
                try {
                    statusLabel.setText(XWikiI18n.t("pdf_saved", get()));
                } catch (Exception failure) {
                    Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                    statusLabel.setText(XWikiI18n.t("pdf_failed", cause.getMessage()));
                }
            }
        }.execute();
    }

    private void openFullScreen() {
        if (current == null) return;
        if (fullScreen == null) {
            fullScreen = new XWikiFullScreen(SwingUtilities.getWindowAncestor(this), this::showNeighbour);
        }
        fillFullScreen();
        fullScreen.open(this);
    }

    /** Puts the current file into the full-screen reader, replacing what it showed before. */
    private void fillFullScreen() {
        if (current == null || fullScreen == null) return;
        fullScreen.setView(XWikiViews.component(current, this::openLink), current.title());
    }

    /** Shows the previous (-1) or next (+1) file of the list; used by the full-screen reader. */
    private void showNeighbour(int step) {
        if (listModel.isEmpty()) return;
        int index = fileList.getSelectedIndex();
        int next = index < 0 ? 0 : Math.max(0, Math.min(listModel.size() - 1, index + step));
        if (next != index) {
            fileList.setSelectedIndex(next);
            fileList.ensureIndexIsVisible(next);
        }
    }

    private void showMessage(String text) {
        current = null;
        attachmentRow.setVisible(false);
        fullScreenButton.setEnabled(false);
        browserButton.setEnabled(false);
        pdfButton.setEnabled(false);
        setView(XWikiViews.message(text));
    }

    private void setView(JComponent component) {
        viewHolder.removeAll();
        viewHolder.add(component, BorderLayout.CENTER);
        viewHolder.revalidate();
        viewHolder.repaint();
    }
}
