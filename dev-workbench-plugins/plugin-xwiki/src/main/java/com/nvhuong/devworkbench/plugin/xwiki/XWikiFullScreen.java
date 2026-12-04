package com.nvhuong.devworkbench.plugin.xwiki;

import javax.swing.*;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.IntConsumer;

/**
 * Full-screen reader. It opens on the screen that shows the application (not always the main screen) and uses the
 * system full-screen mode when the screen supports it, so the menu bar, the Dock or the task bar are hidden. Where
 * that mode is not available it covers the whole screen with a borderless window.
 */
final class XWikiFullScreen {

    private final JFrame frame;
    private final JLabel titleLabel = new JLabel();
    private final JPanel content = new JPanel(new BorderLayout());
    private GraphicsDevice device;
    private double scale = 1.0;

    /**
     * @param owner    the application window; closing it closes the reader
     * @param navigate called with -1 or +1 to show the previous or next file of the folder
     */
    XWikiFullScreen(Window owner, IntConsumer navigate) {
        frame = new JFrame();
        frame.setUndecorated(true);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                close();
            }
        });
        if (owner != null) {
            frame.setIconImages(owner.getIconImages());
            owner.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent event) {
                    close();
                }
            });
        }

        JButton previous = button(XWikiI18n.t("previous"), () -> navigate.accept(-1));
        JButton next = button(XWikiI18n.t("next"), () -> navigate.accept(1));
        JButton zoomOut = button(XWikiI18n.t("zoom_out"), () -> zoom(-1));
        JButton zoomReset = button("100%", () -> zoom(0));
        JButton zoomIn = button(XWikiI18n.t("zoom_in"), () -> zoom(1));
        JButton close = button(XWikiI18n.t("close_fullscreen"), this::close);

        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        left.add(previous);
        left.add(next);
        left.add(Box.createHorizontalStrut(8));
        left.add(titleLabel);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(zoomOut);
        right.add(zoomReset);
        right.add(zoomIn);
        right.add(close);
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground")),
                BorderFactory.createEmptyBorder(6, 6, 6, 6)));
        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout());
        root.add(bar, BorderLayout.NORTH);
        root.add(content, BorderLayout.CENTER);
        frame.setContentPane(root);

        JRootPane rootPane = frame.getRootPane();
        int menu = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), this::close);
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, menu), () -> zoom(1));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, menu | InputEvent.SHIFT_DOWN_MASK), () -> zoom(1));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, menu), () -> zoom(1));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_ADD, menu), () -> zoom(1));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, menu), () -> zoom(-1));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, menu), () -> zoom(-1));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_0, menu), () -> zoom(0));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK), () -> navigate.accept(-1));
        bind(rootPane, KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, InputEvent.ALT_DOWN_MASK), () -> navigate.accept(1));
    }

    boolean isOpen() {
        return frame.isVisible();
    }

    /** Shows {@code view} in the reader, keeping the zoom level of the previous page. */
    void setView(JComponent view, String title) {
        content.removeAll();
        if (view instanceof XWikiBrowser browser) browser.setScale(scale);
        content.add(view, BorderLayout.CENTER);
        frame.setTitle(title);
        titleLabel.setText(title);
        content.revalidate();
        content.repaint();
        if (frame.isVisible()) view.requestFocusInWindow();
    }

    /** Opens the reader on the screen of {@code near}. */
    void open(Component near) {
        if (frame.isVisible()) {
            frame.toFront();
            return;
        }
        device = screenOf(near);
        Rectangle bounds = device.getDefaultConfiguration().getBounds();
        frame.setBounds(bounds);
        boolean systemFullScreen = false;
        if (device.isFullScreenSupported()) {
            try {
                device.setFullScreenWindow(frame);
                systemFullScreen = device.getFullScreenWindow() == frame;
            } catch (RuntimeException unsupported) {
                systemFullScreen = false;
            }
        }
        if (!systemFullScreen) {
            frame.setBounds(bounds);
            frame.setVisible(true);
        }
        frame.toFront();
        frame.requestFocus();
        if (content.getComponentCount() > 0) content.getComponent(0).requestFocusInWindow();
    }

    void close() {
        if (device != null && device.getFullScreenWindow() == frame) {
            try {
                device.setFullScreenWindow(null);
            } catch (RuntimeException ignored) {
                // the window is hidden below anyway
            }
        }
        frame.setVisible(false);
    }

    /** Zoom in (+1), out (-1) or back to 100% (0). */
    void zoom(int direction) {
        if (content.getComponentCount() == 0 || !(content.getComponent(0) instanceof XWikiBrowser browser)) return;
        if (direction > 0) browser.zoomIn();
        else if (direction < 0) browser.zoomOut();
        else browser.resetZoom();
        scale = browser.scale();
    }

    /** The screen that shows most of {@code component}; the default screen when it is not shown. */
    static GraphicsDevice screenOf(Component component) {
        GraphicsConfiguration configuration = component == null ? null : component.getGraphicsConfiguration();
        if (configuration != null) return configuration.getDevice();
        return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
    }

    private static JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.setFocusable(false);
        button.addActionListener(event -> action.run());
        return button;
    }

    private static void bind(JRootPane root, KeyStroke key, Runnable action) {
        String name = "xwiki-fullscreen-" + key;
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key, name);
        root.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                action.run();
            }
        });
    }
}
