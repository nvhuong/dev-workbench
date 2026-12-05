package com.nvhuong.devworkbench.plugin.xwiki;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Opens a local HTML file in a web browser with the commands of the operating system, so it also works where Java
 * runs headless (the MCP server): {@code open} on macOS, {@code start} on Windows, the browser or {@code xdg-open}
 * on Linux.
 */
final class XWikiBrowserLauncher {

    /** Browsers the launcher knows; {@code default} is the system default browser. */
    static final List<String> BROWSERS = List.of("default", "chrome", "edge", "firefox", "safari");

    private XWikiBrowserLauncher() {
    }

    /** Opens {@code file} in {@code browser}; the first command that starts successfully wins. */
    static void open(Path file, String browser) throws IOException {
        List<List<String>> candidates = commands(System.getProperty("os.name", ""), browser, file);
        IOException last = null;
        for (List<String> command : candidates) {
            try {
                Process process = new ProcessBuilder(command).redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                // Launchers (open, cmd, xdg-open) end quickly; a browser started directly keeps running.
                if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() == 0) return;
                last = new IOException(String.join(" ", command) + " exited with " + process.exitValue());
            } catch (IOException notFound) {
                last = notFound;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted while opening the browser", interrupted);
            }
        }
        throw new IOException("cannot open " + browserName(browser) + ": "
                + (last == null ? "no command for this system" : last.getMessage()));
    }

    /** The commands to try, in order, for this system and browser. */
    static List<List<String>> commands(String osName, String browser, Path file) {
        String os = osName.toLowerCase(Locale.ROOT);
        String which = browser == null || browser.isBlank() ? "default" : browser.trim().toLowerCase(Locale.ROOT);
        if (!BROWSERS.contains(which)) {
            throw new IllegalArgumentException("browser must be one of " + BROWSERS);
        }
        String path = file.toAbsolutePath().toString();
        String uri = file.toAbsolutePath().toUri().toString();
        List<List<String>> commands = new ArrayList<>();
        if (os.contains("mac") || os.contains("darwin")) {
            switch (which) {
                case "chrome" -> commands.add(List.of("open", "-a", "Google Chrome", path));
                case "edge" -> commands.add(List.of("open", "-a", "Microsoft Edge", path));
                case "firefox" -> commands.add(List.of("open", "-a", "Firefox", path));
                case "safari" -> commands.add(List.of("open", "-a", "Safari", path));
                default -> commands.add(List.of("open", path));
            }
        } else if (os.contains("win")) {
            switch (which) {
                case "chrome" -> commands.add(List.of("cmd", "/c", "start", "chrome", uri));
                case "edge" -> commands.add(List.of("cmd", "/c", "start", "msedge", uri));
                case "firefox" -> commands.add(List.of("cmd", "/c", "start", "firefox", uri));
                case "safari" -> throw new IllegalArgumentException("Safari is only available on macOS");
                default -> commands.add(List.of("rundll32", "url.dll,FileProtocolHandler", uri));
            }
        } else {
            switch (which) {
                case "chrome" -> {
                    for (String name : List.of("google-chrome", "google-chrome-stable", "chromium", "chromium-browser")) {
                        commands.add(List.of(name, uri));
                    }
                }
                case "edge" -> commands.add(List.of("microsoft-edge", uri));
                case "firefox" -> commands.add(List.of("firefox", uri));
                case "safari" -> throw new IllegalArgumentException("Safari is only available on macOS");
                default -> commands.add(List.of("xdg-open", uri));
            }
        }
        return commands;
    }

    private static String browserName(String browser) {
        return browser == null || browser.isBlank() || browser.equalsIgnoreCase("default") ? "the default browser" : browser;
    }
}
