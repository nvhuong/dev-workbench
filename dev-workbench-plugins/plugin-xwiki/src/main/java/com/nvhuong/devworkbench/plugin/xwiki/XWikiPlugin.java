package com.nvhuong.devworkbench.plugin.xwiki;

import com.nvhuong.devworkbench.plugin.api.DevWorkbenchPlugin;
import com.nvhuong.devworkbench.plugin.api.PluginContext;
import com.nvhuong.devworkbench.plugin.api.PluginContributionSupport;

public class XWikiPlugin implements DevWorkbenchPlugin {
    @Override
    public void onLoad(PluginContext context) {
        context.registerI18nBundle(XWikiI18n.BUNDLE);
        PluginContributionSupport.registerToolbox(context, "xwiki", XWikiI18n.t("title"), "icons/xwiki.svg",
                "toolbox.group.dev", XWikiI18n.t("group"), () -> new XWikiPanel(context.storage()), XWikiPlugin.class);
        XWikiMcpTools.register(context);
    }
}
