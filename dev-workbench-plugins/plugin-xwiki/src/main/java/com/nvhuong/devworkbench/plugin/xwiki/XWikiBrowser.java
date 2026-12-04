package com.nvhuong.devworkbench.plugin.xwiki;

import org.w3c.dom.Document;
import org.xhtmlrenderer.resource.ImageResource;
import org.xhtmlrenderer.simple.FSScrollPane;
import org.xhtmlrenderer.simple.XHTMLPanel;
import org.xhtmlrenderer.swing.BasicPanel;
import org.xhtmlrenderer.swing.FSMouseListener;
import org.xhtmlrenderer.swing.LinkListener;
import org.xhtmlrenderer.swing.NaiveUserAgent;
import org.xml.sax.InputSource;
import org.xwiki.xml.html.HTMLCleaner;

import javax.swing.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.StringReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shows an XHTML page with Flying Saucer, a Java XHTML/CSS renderer, so that the XWiki styles apply like in a
 * browser. Links inside the page ({@code #anchor}) scroll; other links go to {@code onLink}.
 */
final class XWikiBrowser extends JPanel {

    private static final double MIN_SCALE = 0.5;
    private static final double MAX_SCALE = 3.0;
    private static final Pattern STYLE = Pattern.compile("(<style[^>]*>)(.*?)(</style>)", Pattern.DOTALL);
    private static final Pattern PIXELS = Pattern.compile("(\\d+(?:\\.\\d+)?)px");

    private final XHTMLPanel panel;
    private final FSScrollPane scroll;
    private final String xhtml;
    private final String base;
    private double scale = 1.0;

    XWikiBrowser(String xhtml, Path baseDir, Consumer<String> onLink) {
        super(new BorderLayout());
        panel = new XHTMLPanel(new UserAgent());
        panel.setBackground(Color.WHITE);
        for (FSMouseListener listener : new ArrayList<>(panel.getMouseTrackingListeners())) {
            if (listener instanceof LinkListener) panel.removeMouseTrackingListener(listener);
        }
        panel.addMouseTrackingListener(new LinkListener() {
            @Override
            public void linkClicked(BasicPanel source, String uri) {
                if (uri == null || uri.isBlank()) return;
                if (uri.startsWith("#")) {
                    super.linkClicked(source, uri);
                } else if (onLink != null) {
                    onLink.accept(uri);
                }
            }
        });
        this.xhtml = xhtml;
        this.base = baseDir == null ? null : baseDir.toUri().toString();
        panel.setDocument(parse(xhtml), base);
        scroll = new FSScrollPane(panel);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getHorizontalScrollBar().setUnitIncrement(18);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        add(scroll, BorderLayout.CENTER);
    }

    void zoomIn() {
        setScale(scale * 1.15);
    }

    void zoomOut() {
        setScale(scale / 1.15);
    }

    void resetZoom() {
        setScale(1.0);
    }

    double scale() {
        return scale;
    }

    /**
     * Zooms like a browser: every pixel size of the page style is multiplied, then the page is laid out again, so
     * text, spacing and boxes grow together and lines wrap to the window width.
     */
    void setScale(double value) {
        double next = Math.max(MIN_SCALE, Math.min(MAX_SCALE, value));
        if (Math.abs(next - scale) < 0.001) return;
        scale = next;
        JScrollBar bar = scroll.getVerticalScrollBar();
        double position = bar.getMaximum() == 0 ? 0 : (double) bar.getValue() / bar.getMaximum();
        panel.setDocument(parse(scaled(xhtml, scale)), base);
        SwingUtilities.invokeLater(() -> bar.setValue((int) Math.round(position * bar.getMaximum())));
    }

    /** The page with the pixel sizes of its style sheet multiplied by {@code factor}. */
    static String scaled(String xhtml, double factor) {
        if (Math.abs(factor - 1.0) < 0.001) return xhtml;
        Matcher style = STYLE.matcher(xhtml);
        if (!style.find()) return xhtml;
        Matcher pixels = PIXELS.matcher(style.group(2));
        StringBuilder css = new StringBuilder();
        while (pixels.find()) {
            double size = Double.parseDouble(pixels.group(1)) * factor;
            pixels.appendReplacement(css, String.format(Locale.ROOT, "%.1fpx", size));
        }
        pixels.appendTail(css);
        return xhtml.substring(0, style.start(2)) + css + xhtml.substring(style.end(2));
    }

    /** Parses the page as XML; markup that is not well formed is repaired with the XWiki HTML cleaner. */
    static Document parse(String xhtml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xhtml)));
        } catch (Exception malformed) {
            try {
                HTMLCleaner cleaner = XWikiRendering.components().getInstance(HTMLCleaner.class);
                return cleaner.clean(new StringReader(xhtml));
            } catch (Exception failure) {
                throw new IllegalStateException("cannot read the rendered page: " + malformed.getMessage(), failure);
            }
        }
    }

    /** Loads images like the default agent, and draws SVG images with Batik. */
    private static final class UserAgent extends NaiveUserAgent {
        @Override
        public ImageResource getImageResource(String uri) {
            if (uri != null && uri.toLowerCase(Locale.ROOT).split("[?#]")[0].endsWith(".svg")) {
                String resolved = resolveURI(uri);
                ImageResource cached = _imageCache.get(resolved);
                if (cached != null) return cached;
                BufferedImage image = resolved == null ? null : XWikiSvg.read(resolved);
                if (image != null) {
                    ImageResource resource = createImageResource(resolved, image);
                    _imageCache.put(resolved, resource);
                    return resource;
                }
            }
            return super.getImageResource(uri);
        }
    }
}
