package com.nvhuong.devworkbench.plugin.xwiki;

import com.nvhuong.devworkbench.util.FileChooserUtil;
import com.nvhuong.devworkbench.plugin.api.PluginStorage;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Toolbox panel: pick a folder, choose any file in it. XWiki pages are rendered the way the wiki shows them,
 * images are shown inline, text is shown as text and other files are opened with the system application.
 * Attachments of an XWiki XML export are listed next to the page.
 */
final class XWikiPanel extends JPanel {
    private static final String LAST_FOLDER_FILE = "last-folder.txt";

    private final PluginStorage storage;
    private final DefaultListModel<Path> listModel = new DefaultListModel<>();
    private final JList<Path> fileList = new JList<>(listModel);
    private final JTextField filterField = new JTextField();
    private final JLabel folderLabel = new JLabel();
    private final JLabel statusLabel = new JLabel(" ");
    private final JButton fullScreenButton = new JButton();
    private final JPanel attachmentRow = new JPanel(new BorderLayout(6, 0));
    private final JComboBox<Path> attachmentBox = new JComboBox<>();
    private final JPanel viewHolder = new JPanel(new BorderLayout());

    private List<Path> allFiles = List.of();
    private Path folder;
    private XWikiViews.Shown current;
    private boolean updatingAttachments;
    private int loadSerial;
    private JDialog fullScreenDialog;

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

        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.add(chooseButton);
        buttons.add(refreshButton);
        buttons.add(fullScreenButton);
        toolbar.add(buttons, BorderLayout.WEST);
        folderLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        toolbar.add(folderLabel, BorderLayout.CENTER);
        add(toolbar, BorderLayout.NORTH);

        fileList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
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
        restoreLastFolder();
    }

    private void restoreLastFolder() {
        try {
            Optional<String> saved = storage.readString(LAST_FOLDER_FILE);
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
                    allFiles = get();
                    applyFilter();
                    try {
                        storage.writeString(LAST_FOLDER_FILE, path.toString());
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
                    setView(XWikiViews.component(shown));
                    fullScreenButton.setEnabled(true);
                    statusLabel.setText(displayName(shown.file()));
                    if (fromList) updateAttachments(shown);
                    if (fullScreenDialog != null && fullScreenDialog.isDisplayable()) fillFullScreen();
                } catch (Exception failure) {
                    current = null;
                    fullScreenButton.setEnabled(false);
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

    private String displayName(Path file) {
        if (folder != null && file.startsWith(folder)) return folder.relativize(file).toString();
        return String.valueOf(file.getFileName());
    }

    private void openFullScreen() {
        if (current == null) return;
        if (fullScreenDialog == null || !fullScreenDialog.isDisplayable()) {
            fullScreenDialog = new JDialog(SwingUtilities.getWindowAncestor(this), "", Dialog.ModalityType.MODELESS);
            JButton close = new JButton(XWikiI18n.t("close"));
            close.addActionListener(event -> fullScreenDialog.dispose());
            JPanel top = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            top.add(close);
            JPanel content = new JPanel(new BorderLayout());
            content.add(top, BorderLayout.NORTH);
            fullScreenDialog.setContentPane(content);
            fullScreenDialog.getRootPane().registerKeyboardAction(event -> fullScreenDialog.dispose(),
                    KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
            Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            fullScreenDialog.setBounds(screen);
        }
        fillFullScreen();
        fullScreenDialog.setVisible(true);
    }

    /** Puts the current file into the full-screen window, replacing what it showed before. */
    private void fillFullScreen() {
        if (current == null) return;
        JPanel content = (JPanel) fullScreenDialog.getContentPane();
        Component old = ((BorderLayout) content.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        if (old != null) content.remove(old);
        content.add(XWikiViews.component(current), BorderLayout.CENTER);
        fullScreenDialog.setTitle(current.title());
        content.revalidate();
        content.repaint();
    }

    private void showMessage(String text) {
        current = null;
        attachmentRow.setVisible(false);
        fullScreenButton.setEnabled(false);
        setView(XWikiViews.message(text));
    }

    private void setView(JComponent component) {
        viewHolder.removeAll();
        viewHolder.add(component, BorderLayout.CENTER);
        viewHolder.revalidate();
        viewHolder.repaint();
    }
}
