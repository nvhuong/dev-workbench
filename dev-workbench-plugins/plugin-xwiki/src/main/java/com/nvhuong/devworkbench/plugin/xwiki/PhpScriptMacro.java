package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;

import javax.inject.Named;
import javax.inject.Singleton;

/** Notice in place of the {@code php} macro, which only runs on the wiki server. */
@Component
@Named("php")
@Singleton
public class PhpScriptMacro extends ScriptMacro {
    public PhpScriptMacro() {
        super("php");
    }
}
