package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;

import javax.inject.Named;
import javax.inject.Singleton;

/** Notice in place of the {@code groovy} macro, which only runs on the wiki server. */
@Component
@Named("groovy")
@Singleton
public class GroovyScriptMacro extends ScriptMacro {
    public GroovyScriptMacro() {
        super("groovy");
    }
}
