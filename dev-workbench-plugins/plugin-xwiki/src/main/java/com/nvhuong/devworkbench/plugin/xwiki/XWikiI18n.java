package com.nvhuong.devworkbench.plugin.xwiki;

import com.nvhuong.devworkbench.util.I18nUtil;

final class XWikiI18n {
    static final String BUNDLE = "xwiki-messages";

    private XWikiI18n() {
    }

    static String t(String key, Object... args) {
        return I18nUtil.getMessage(BUNDLE, XWikiI18n.class.getClassLoader(), "xwiki." + key, args);
    }
}
