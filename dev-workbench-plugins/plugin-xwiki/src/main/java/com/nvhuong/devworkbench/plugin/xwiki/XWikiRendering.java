package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.embed.EmbeddableComponentManager;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.component.manager.ComponentManager;
import org.xwiki.rendering.block.XDOM;
import org.xwiki.rendering.parser.Parser;
import org.xwiki.rendering.renderer.BlockRenderer;
import org.xwiki.rendering.renderer.printer.DefaultWikiPrinter;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.transformation.Transformation;
import org.xwiki.rendering.transformation.TransformationContext;

import java.io.StringReader;

/**
 * Renders wiki pages to XHTML with the XWiki Rendering library, the engine the wiki itself uses: the same parser,
 * the same macros (info, warning, error, success, box, toc, html, footnotes, id, comment) and the same XHTML
 * renderer. Macros that need the wiki server are replaced by {@link CodeMacro}, {@link VelocityMacro} and
 * {@link ScriptMacro}.
 */
final class XWikiRendering {

    private static volatile ComponentManager components;
    /** What the XHTML is for; macros such as plantuml adapt their output to it. */
    enum Mode { SCREEN, TEXT, PRINT }

    private static final ThreadLocal<Mode> MODE = ThreadLocal.withInitial(() -> Mode.SCREEN);

    private XWikiRendering() {
    }

    /** XHTML fragment for the page source, with macros executed. Unknown syntaxes are read as XWiki 2.1. */
    static String toXhtml(String source, String syntaxId) throws Exception {
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(XWikiRendering.class.getClassLoader());
        try {
            ComponentManager manager = components();
            Syntax syntax = canParse(syntaxId) ? Syntax.valueOf(syntaxId.trim()) : Syntax.XWIKI_2_1;
            Parser parser = manager.getInstance(Parser.class, syntax.toIdString());
            XDOM xdom = parser.parse(new StringReader(source == null ? "" : source));
            TransformationContext context = new TransformationContext(xdom, syntax);
            context.setId("xwiki-viewer");
            context.setTargetSyntax(Syntax.XHTML_1_0);
            manager.<Transformation>getInstance(Transformation.class, "macro").transform(xdom, context);
            BlockRenderer renderer = manager.getInstance(BlockRenderer.class, Syntax.XHTML_1_0.toIdString());
            DefaultWikiPrinter printer = new DefaultWikiPrinter();
            renderer.render(xdom, printer);
            return printer.toString();
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    /**
     * XHTML meant to be turned into text (Markdown for MCP clients): diagrams keep their source instead of being
     * drawn as images.
     */
    static String toTextXhtml(String source, String syntaxId) throws Exception {
        return toXhtml(source, syntaxId, Mode.TEXT);
    }

    /** XHTML meant for PDF: diagrams are drawn as SVG so that they stay sharp when printed. */
    static String toPrintXhtml(String source, String syntaxId) throws Exception {
        return toXhtml(source, syntaxId, Mode.PRINT);
    }

    static String toXhtml(String source, String syntaxId, Mode mode) throws Exception {
        Mode previous = MODE.get();
        MODE.set(mode);
        try {
            return toXhtml(source, syntaxId);
        } finally {
            MODE.set(previous);
        }
    }

    /** The output mode of the rendering running on this thread. */
    static Mode mode() {
        return MODE.get();
    }

    /** True while {@link #toTextXhtml} runs on this thread; macros then prefer source over images. */
    static boolean textMode() {
        return MODE.get() == Mode.TEXT;
    }

    /** True when the page syntax (for example xwiki/2.0, xwiki/2.1, xhtml/1.0) has a parser here. */
    static boolean canParse(String syntaxId) {
        if (syntaxId == null || syntaxId.isBlank()) return false;
        try {
            return components().hasComponent(Parser.class, syntaxId.trim());
        } catch (ComponentLookupException | RuntimeException unavailable) {
            return false;
        }
    }

    /** Loads the rendering components in the background so that the first page opens quickly. */
    static void warmUp() {
        Thread thread = new Thread(() -> {
            try {
                toXhtml("= warm up =", "xwiki/2.1");
            } catch (Exception | LinkageError ignored) {
                // the real rendering reports the problem
            }
        }, "xwiki-rendering-warm-up");
        thread.setDaemon(true);
        thread.start();
    }

    static ComponentManager components() throws ComponentLookupException {
        ComponentManager manager = components;
        if (manager == null) {
            synchronized (XWikiRendering.class) {
                manager = components;
                if (manager == null) {
                    ClassLoader previous = Thread.currentThread().getContextClassLoader();
                    Thread.currentThread().setContextClassLoader(XWikiRendering.class.getClassLoader());
                    try {
                        EmbeddableComponentManager embeddable = new EmbeddableComponentManager();
                        embeddable.initialize(XWikiRendering.class.getClassLoader());
                        components = manager = embeddable;
                    } finally {
                        Thread.currentThread().setContextClassLoader(previous);
                    }
                }
            }
        }
        return manager;
    }
}
