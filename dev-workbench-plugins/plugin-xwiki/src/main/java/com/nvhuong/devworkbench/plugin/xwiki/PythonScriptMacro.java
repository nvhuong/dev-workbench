package com.nvhuong.devworkbench.plugin.xwiki;

import org.xwiki.component.annotation.Component;

import javax.inject.Named;
import javax.inject.Singleton;

/** Notice in place of the {@code python} macro, which only runs on the wiki server. */
@Component
@Named("python")
@Singleton
public class PythonScriptMacro extends ScriptMacro {
    public PythonScriptMacro() {
        super("python");
    }
}
