package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.RawBlock;
import org.xwiki.rendering.macro.AbstractMacro;
import org.xwiki.rendering.macro.MacroExecutionException;
import org.xwiki.rendering.macro.descriptor.DefaultContentDescriptor;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.transformation.MacroTransformationContext;

import javax.inject.Named;
import javax.inject.Singleton;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * The PlantUML macro of the wiki ({@code {{plantuml}}...{{/plantuml}}}). The diagram is drawn on this computer with
 * {@link XWikiPlantUml}; the {@code server} parameter of the wiki macro is accepted and ignored.
 */
@Component
@Named("plantuml")
@Singleton
public class PlantUmlMacro extends AbstractMacro<PlantUmlMacro.Parameters> {

    /** Parameters of the wiki macro. */
    public static class Parameters {
        private String server;
        private String format;

        public String getServer() {
            return server;
        }

        public void setServer(String server) {
            this.server = server;
        }

        public String getFormat() {
            return format;
        }

        public void setFormat(String format) {
            this.format = format;
        }
    }

    public PlantUmlMacro() {
        super("PlantUML", "Draws a PlantUML diagram.", new DefaultContentDescriptor("The diagram", true),
                Parameters.class);
        setDefaultCategories(Set.of(DEFAULT_CATEGORY_CONTENT));
    }

    @Override
    public boolean supportsInlineMode() {
        return true;
    }

    @Override
    public List<Block> execute(Parameters parameters, String content, MacroTransformationContext context)
            throws MacroExecutionException {
        if (XWikiRendering.textMode()) {
            String code = "<pre class=\"plantuml-source\">" + XWikiHtml.escape(XWikiPlantUml.source(content, false))
                    + "</pre>";
            return List.of(new RawBlock(code, Syntax.XHTML_1_0));
        }
        Path image;
        try {
            image = XWikiRendering.mode() == XWikiRendering.Mode.PRINT ? XWikiPlantUml.svg(content)
                    : XWikiPlantUml.png(content);
        } catch (IOException failure) {
            throw new MacroExecutionException(failure.getMessage(), failure);
        }
        String img = "<img src=\"" + XWikiHtml.escape(image.toUri().toString()) + "\" alt=\"PlantUML\"/>";
        if (context.isInline()) return List.of(new RawBlock(img, Syntax.XHTML_1_0));
        return List.of(new RawBlock("<div class=\"plantuml\">" + img + "</div>", Syntax.XHTML_1_0));
    }
}
