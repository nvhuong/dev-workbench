package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.macro.AbstractMacro;
import org.xwiki.rendering.macro.MacroContentParser;
import org.xwiki.rendering.macro.MacroExecutionException;
import org.xwiki.rendering.macro.descriptor.DefaultContentDescriptor;
import org.xwiki.rendering.transformation.MacroTransformationContext;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pages often wrap their wiki content in a velocity macro. The viewer cannot run Velocity (it needs the wiki
 * server), so it drops the directive lines ({@code #set}, {@code #if}, {@code #foreach}, ...) and comments and renders
 * the remaining wiki text, which is what most of those pages show.
 */
@Component
@Named("velocity")
@Singleton
public class VelocityMacro extends AbstractMacro<VelocityMacro.Parameters> {

    private static final Pattern BLOCK_COMMENT = Pattern.compile("#\\*.*?\\*#", Pattern.DOTALL);
    private static final Pattern LINE_COMMENT = Pattern.compile("##[^\\n]*");
    private static final Pattern DIRECTIVE_LINE = Pattern.compile(
            "^\\s*#\\{?(?:set|if|elseif|else|end|foreach|macro|include|parse|stop|break|define|evaluate)\\b.*$");

    /** The velocity macro takes parameters on the wiki; they do not change what the viewer shows. */
    public static class Parameters {
        private String wiki;
        private String filter;
        private String output;

        public String getWiki() {
            return wiki;
        }

        public void setWiki(String wiki) {
            this.wiki = wiki;
        }

        public String getFilter() {
            return filter;
        }

        public void setFilter(String filter) {
            this.filter = filter;
        }

        public String getOutput() {
            return output;
        }

        public void setOutput(String output) {
            this.output = output;
        }
    }

    @Inject
    private MacroContentParser contentParser;

    public VelocityMacro() {
        super("Velocity", "Shows the wiki text of a velocity script without running it.",
                new DefaultContentDescriptor("The script", false), Parameters.class);
        setDefaultCategories(Set.of(DEFAULT_CATEGORY_DEVELOPMENT));
    }

    @Override
    public boolean supportsInlineMode() {
        return true;
    }

    @Override
    public List<Block> execute(Parameters parameters, String content, MacroTransformationContext context)
            throws MacroExecutionException {
        String text = wikiText(content);
        if (text.isBlank()) return List.of();
        return contentParser.parse(text, context, true, context.isInline()).getChildren();
    }

    /** The script without Velocity comments and directive lines. */
    static String wikiText(String script) {
        if (script == null) return "";
        String text = BLOCK_COMMENT.matcher(script).replaceAll("");
        text = LINE_COMMENT.matcher(text).replaceAll("");
        StringBuilder out = new StringBuilder(text.length());
        for (String line : text.split("\n", -1)) {
            if (DIRECTIVE_LINE.matcher(line).matches()) continue;
            if (!out.isEmpty()) out.append('\n');
            out.append(line);
        }
        return out.toString().strip();
    }
}
