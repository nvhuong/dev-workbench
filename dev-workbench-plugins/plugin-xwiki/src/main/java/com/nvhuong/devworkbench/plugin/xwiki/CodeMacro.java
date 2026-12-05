package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.GroupBlock;
import org.xwiki.rendering.block.RawBlock;
import org.xwiki.rendering.macro.AbstractMacro;
import org.xwiki.rendering.macro.descriptor.DefaultContentDescriptor;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.transformation.MacroTransformationContext;

import javax.inject.Named;
import javax.inject.Singleton;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The XWiki code macro. On the wiki it comes with the platform and is highlighted with Pygments; here the same
 * markup ({@code div.box > div.code}) is produced with {@link XWikiCodeHighlighter}.
 */
@Component
@Named("code")
@Singleton
public class CodeMacro extends AbstractMacro<CodeMacro.Parameters> {

    /** Parameters of the code macro; only the language matters for the viewer. */
    public static class Parameters {
        private String language;
        private String layout;
        private String source;

        public String getLanguage() {
            return language;
        }

        public void setLanguage(String language) {
            this.language = language;
        }

        public String getLayout() {
            return layout;
        }

        public void setLayout(String layout) {
            this.layout = layout;
        }

        public String getSource() {
            return source;
        }

        public void setSource(String source) {
            this.source = source;
        }
    }

    public CodeMacro() {
        super("Code", "Highlights source code.", new DefaultContentDescriptor("The code to show", false),
                Parameters.class);
        setDefaultCategories(Set.of(DEFAULT_CATEGORY_FORMATTING));
    }

    @Override
    public boolean supportsInlineMode() {
        return true;
    }

    @Override
    public List<Block> execute(Parameters parameters, String content, MacroTransformationContext context) {
        String html = XWikiCodeHighlighter.highlight(content == null ? "" : content, parameters.getLanguage());
        if (context.isInline()) {
            return List.of(new RawBlock("<code class=\"code\">" + html + "</code>", Syntax.XHTML_1_0));
        }
        String language = parameters.getLanguage() == null ? "" : parameters.getLanguage().trim();
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("class", "code");
        if (!language.isEmpty()) attributes.put("data-language", language);
        Block code = new GroupBlock(List.of(new RawBlock(html, Syntax.XHTML_1_0)), attributes);
        return List.of(new GroupBlock(List.of(code), Map.of("class", "box")));
    }
}
