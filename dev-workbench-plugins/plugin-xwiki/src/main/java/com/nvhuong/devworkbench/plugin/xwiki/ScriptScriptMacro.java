package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;

import javax.inject.Named;
import javax.inject.Singleton;

/** Notice in place of the {@code script} macro, which only runs on the wiki server. */
@Component
@Named("script")
@Singleton
public class ScriptScriptMacro extends ScriptMacro {
    public ScriptScriptMacro() {
        super("script");
    }
}
