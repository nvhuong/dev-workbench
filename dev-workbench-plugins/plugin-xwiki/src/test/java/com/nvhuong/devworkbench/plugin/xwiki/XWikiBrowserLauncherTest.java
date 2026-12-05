package com.nvhuong.devworkbench.plugin.xwiki;

import org.testng.annotations.Test;

import java.nio.file.Path;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.expectThrows;

public class XWikiBrowserLauncherTest {

    private static final Path FILE = Path.of("/tmp/x/Page.html");

    @Test
    public void macUsesOpenWithTheApplicationName() {
        assertEquals(XWikiBrowserLauncher.commands("Mac OS X", "chrome", FILE),
                List.of(List.of("open", "-a", "Google Chrome", FILE.toAbsolutePath().toString())));
        assertEquals(XWikiBrowserLauncher.commands("Mac OS X", "default", FILE),
                List.of(List.of("open", FILE.toAbsolutePath().toString())));
        assertEquals(XWikiBrowserLauncher.commands("Mac OS X", null, FILE).get(0).get(0), "open");
    }

    @Test
    public void windowsUsesStartAndTheDefaultHandler() {
        String uri = FILE.toAbsolutePath().toUri().toString();
        assertEquals(XWikiBrowserLauncher.commands("Windows 11", "chrome", FILE),
                List.of(List.of("cmd", "/c", "start", "chrome", uri)));
        assertEquals(XWikiBrowserLauncher.commands("Windows 11", "default", FILE),
                List.of(List.of("rundll32", "url.dll,FileProtocolHandler", uri)));
    }

    @Test
    public void linuxTriesTheChromeVariants() {
        List<List<String>> commands = XWikiBrowserLauncher.commands("Linux", "chrome", FILE);
        assertEquals(commands.stream().map(command -> command.get(0)).toList(),
                List.of("google-chrome", "google-chrome-stable", "chromium", "chromium-browser"));
        assertEquals(XWikiBrowserLauncher.commands("Linux", "default", FILE).get(0).get(0), "xdg-open");
    }

    @Test
    public void unknownOrUnavailableBrowsersAreRefused() {
        expectThrows(IllegalArgumentException.class, () -> XWikiBrowserLauncher.commands("Linux", "opera", FILE));
        expectThrows(IllegalArgumentException.class, () -> XWikiBrowserLauncher.commands("Windows 10", "safari", FILE));
    }
}
