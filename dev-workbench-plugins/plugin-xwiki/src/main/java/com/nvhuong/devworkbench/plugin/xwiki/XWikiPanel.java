package com.nvhuong.devworkbench.plugin.xwiki;

import com.nvhuong.devworkbench.util.FileChooserUtil;
import com.nvhuong.devworkbench.plugin.api.PluginStorage;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.HyperlinkEvent;
import javax.swing.event.HyperlinkListener;
import javax.swing.text.html.HTMLEditorKit;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Toolbox panel: pick a folder of XWiki pages, choose a page and read it the way the wiki shows it. */
final class XWikiPanel extends JPanel {
    private static final String LAST_FOLDER_FILE = "last-folder.txt";

    private final PluginStorage storage;
    private final DefaultListModel<Path> listModel = new DefaultListModel<>();
    private final JList<Path> pageList = new JList<>(listModel);
    private final JTextField filterField = new JTextField();
    private final JEditorPane view = viewPane();
    private final JLabel folderLabel = new JLabel();
    private final JLabel statusLabel = new JLabel(" ");
    private final JButton fullScreenButton = new JButton();

    private List<Path> allPages = List.of();
    private Path folder;
    private XWikiFiles.Page currentPage;
    private JDialog fullScreenDialog;
    private JEditorPane fullScreenView;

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

        pageList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        pageList.addListSelectionListener(event -> {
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
        left.add(new JScrollPane(pageList), BorderLayout.CENTER);
        left.setPreferredSize(new Dimension(280, 0));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, new JScrollPane(view));
        split.setDividerLocation(280);
        add(split, BorderLayout.CENTER);
        statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        add(statusLabel, BorderLayout.SOUTH);

        view.addHyperlinkListener(links());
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
                return XWikiFiles.listPages(path);
            }

            @Override
            protected void done() {
                try {
                    allPages = get();
                    applyFilter();
                    try {
                        storage.writeString(LAST_FOLDER_FILE, path.toString());
                    } catch (IOException ignored) {
                        // remembering the folder is optional
                    }
                    if (allPages.isEmpty()) {
                        showMessage(XWikiI18n.t("no_pages"));
                    } else {
                        statusLabel.setText(XWikiI18n.t("count", allPages.size())
                                + (allPages.size() >= XWikiFiles.MAX_FILES
                                ? "  " + XWikiI18n.t("truncated", XWikiFiles.MAX_FILES) : ""));
                        pageList.setSelectedIndex(0);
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
        for (Path page : allPages) {
            if (needle.isEmpty() || page.toString().toLowerCase(Locale.ROOT).contains(needle)) {
                listModel.addElement(page);
            }
        }
    }

    private void showSelected() {
        Path relative = pageList.getSelectedValue();
        if (relative == null || folder == null) return;
        Path file = folder.resolve(relative);
        new SwingWorker<String, Void>() {
            private XWikiFiles.Page page;

            @Override
            protected String doInBackground() throws Exception {
                page = XWikiFiles.read(file);
                if (page.isXWiki()) {
                    return XWikiRenderer.render(page.source(), page.directory());
                }
                return XWikiRenderer.document("<p class=\"macro\">"
                        + XWikiRenderer.escape(XWikiI18n.t("not_xwiki", page.syntax())) + "</p><pre class=\"code\"><code>"
                        + XWikiRenderer.escape(page.source()) + "</code></pre>");
            }

            @Override
            protected void done() {
                try {
                    currentPage = page;
                    view.setText(get());
                    view.setCaretPosition(0);
                    fullScreenButton.setEnabled(true);
                    statusLabel.setText(relative.toString());
                    if (fullScreenDialog != null && fullScreenDialog.isVisible()) {
                        fullScreenDialog.setTitle(page.title());
                        fullScreenView.setText(view.getText());
                        fullScreenView.setCaretPosition(0);
                    }
                } catch (Exception failure) {
                    currentPage = null;
                    fullScreenButton.setEnabled(false);
                    showMessage(XWikiI18n.t("read_failed", failure.getCause() == null ? failure.getMessage()
                            : failure.getCause().getMessage()));
                }
            }
        }.execute();
    }

    private void openFullScreen() {
        if (currentPage == null) return;
        if (fullScreenDialog != null) {
            fullScreenDialog.dispose();
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        fullScreenDialog = new JDialog(owner, currentPage.title(), Dialog.ModalityType.MODELESS);
        JEditorPane fullView = viewPane();
        fullScreenView = fullView;
        fullView.setText(view.getText());
        fullView.addHyperlinkListener(links());
        fullView.setCaretPosition(0);

        JButton close = new JButton(XWikiI18n.t("close"));
        close.addActionListener(event -> fullScreenDialog.dispose());
        JPanel top = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        top.add(close);

        JPanel content = new JPanel(new BorderLayout());
        content.add(top, BorderLayout.NORTH);
        content.add(new JScrollPane(fullView), BorderLayout.CENTER);
        fullScreenDialog.setContentPane(content);
        fullScreenDialog.getRootPane().registerKeyboardAction(event -> fullScreenDialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        fullScreenDialog.setBounds(screen);
        fullScreenDialog.setVisible(true);
        fullView.requestFocusInWindow();
    }

    private void showMessage(String text) {
        currentPage = null;
        fullScreenButton.setEnabled(false);
        view.setText(XWikiRenderer.document("<p class=\"macro\">" + XWikiRenderer.escape(text) + "</p>"));
    }

    private static JEditorPane viewPane() {
        JEditorPane pane = new JEditorPane();
        pane.setEditable(false);
        pane.setEditorKit(new HTMLEditorKit());
        pane.setContentType("text/html");
        pane.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        return pane;
    }

    private static HyperlinkListener links() {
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
}
