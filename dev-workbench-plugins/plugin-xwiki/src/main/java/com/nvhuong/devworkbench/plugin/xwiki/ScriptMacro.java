package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.FormatBlock;
import org.xwiki.rendering.block.GroupBlock;
import org.xwiki.rendering.block.ParagraphBlock;
import org.xwiki.rendering.block.WordBlock;
import org.xwiki.rendering.listener.Format;
import org.xwiki.rendering.macro.AbstractMacro;
import org.xwiki.rendering.macro.descriptor.DefaultContentDescriptor;
import org.xwiki.rendering.transformation.MacroTransformationContext;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Script macros (groovy, python, ...) run on the wiki server and print their result there. The viewer shows a
 * short notice in their place instead of an "unknown macro" error.
 */
public abstract class ScriptMacro extends AbstractMacro<ScriptMacro.Parameters> {

    /** Script macros accept parameters on the wiki; the viewer ignores them. */
    public static class Parameters {
        private String output;
        private String wiki;

        public String getOutput() {
            return output;
        }

        public void setOutput(String output) {
            this.output = output;
        }

        public String getWiki() {
            return wiki;
        }

        public void setWiki(String wiki) {
            this.wiki = wiki;
        }
    }

    private final String language;

    protected ScriptMacro(String language) {
        super(language, "Script that only runs on the wiki server.", new DefaultContentDescriptor("The script", false),
                Parameters.class);
        this.language = language;
        setDefaultCategories(Set.of(DEFAULT_CATEGORY_DEVELOPMENT));
    }

    @Override
    public boolean supportsInlineMode() {
        return true;
    }

    @Override
    public List<Block> execute(Parameters parameters, String content, MacroTransformationContext context) {
        String notice = XWikiI18n.t("script_not_run", language);
        if (context.isInline()) {
            return List.of(new FormatBlock(List.of(new WordBlock(notice)), Format.NONE,
                    Map.of("class", "xwiki-viewer-script")));
        }
        return List.of(new GroupBlock(List.of(new ParagraphBlock(List.of(new WordBlock(notice)))),
                Map.of("class", "box plainmessage xwiki-viewer-script")));
    }
}
