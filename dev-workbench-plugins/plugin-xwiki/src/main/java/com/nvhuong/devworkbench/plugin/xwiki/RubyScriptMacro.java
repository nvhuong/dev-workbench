package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;

import javax.inject.Named;
import javax.inject.Singleton;

/** Notice in place of the {@code ruby} macro, which only runs on the wiki server. */
@Component
@Named("ruby")
@Singleton
public class RubyScriptMacro extends ScriptMacro {
    public RubyScriptMacro() {
        super("ruby");
    }
}
