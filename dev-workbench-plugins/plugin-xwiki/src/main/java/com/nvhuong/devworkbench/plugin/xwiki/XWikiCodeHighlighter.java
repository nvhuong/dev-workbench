package com.nvhuong.devworkbench.plugin.xwiki;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small syntax highlighter for the code macro. XWiki highlights code with Pygments on the server; this produces
 * escaped XHTML with the same kind of token classes (keyword, string, comment, number, tag, attribute) so that the
 * page looks close to the wiki without bundling Python.
 */
final class XWikiCodeHighlighter {

    private static final Set<String> C_LIKE_KEYWORDS = Set.of(
            "abstract", "assert", "async", "await", "boolean", "break", "byte", "case", "catch", "char", "class",
            "const", "continue", "def", "default", "delete", "do", "double", "else", "enum", "export", "extends",
            "false", "final", "finally", "float", "for", "from", "function", "if", "implements", "import", "in",
            "instanceof", "int", "interface", "let", "long", "native", "new", "null", "package", "private",
            "protected", "public", "record", "return", "short", "static", "super", "switch", "synchronized", "this",
            "throw", "throws", "transient", "true", "try", "typeof", "undefined", "var", "void", "volatile", "while",
            "yield", "val", "fun", "object", "when", "is", "as", "elif", "lambda", "None", "True", "False", "pass",
            "raise", "with", "and", "or", "not", "self", "func", "go", "struct", "type", "map", "chan", "select");
    private static final Set<String> SQL_KEYWORDS = Set.of(
            "select", "from", "where", "and", "or", "not", "insert", "into", "values", "update", "set", "delete",
            "create", "table", "drop", "alter", "add", "index", "view", "join", "left", "right", "inner", "outer",
            "full", "on", "group", "by", "order", "having", "limit", "offset", "as", "distinct", "union", "all",
            "null", "is", "in", "like", "between", "exists", "case", "when", "then", "else", "end", "primary", "key",
            "foreign", "references", "default", "constraint", "unique", "with", "begin", "commit", "rollback",
            "declare", "procedure", "function", "returns", "return", "if", "loop", "varchar", "varchar2", "number",
            "integer", "int", "bigint", "date", "timestamp", "char", "boolean", "true", "false", "asc", "desc",
            "merge", "using", "matched", "sequence", "grant", "revoke", "trigger", "for", "each", "row", "count",
            "sum", "min", "max", "avg", "coalesce", "nvl", "sysdate");
    private static final Set<String> SHELL_KEYWORDS = Set.of(
            "if", "then", "else", "elif", "fi", "for", "while", "do", "done", "case", "esac", "in", "function",
            "return", "export", "local", "echo", "exit", "set", "unset", "source", "cd", "readonly", "shift");

    /** Comments, strings and numbers shared by the C-like, script and SQL languages. */
    private static final Pattern GENERIC = Pattern.compile(
            "(?<comment>//[^\\n]*|/\\*.*?\\*/|--[^\\n]*|#[^\\n]*)"
                    + "|(?<string>\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'|`(?:\\\\.|[^`\\\\])*`)"
                    + "|(?<number>\\b\\d+(?:\\.\\d+)?[lLfFdD]?\\b|\\b0x[0-9a-fA-F]+\\b)"
                    + "|(?<annotation>@[A-Za-z_][A-Za-z0-9_.]*)"
                    + "|(?<word>[A-Za-z_][A-Za-z0-9_]*)",
            Pattern.DOTALL);
    private static final Pattern MARKUP = Pattern.compile(
            "(?<comment><!--.*?-->)"
                    + "|(?<cdata><!\\[CDATA\\[.*?]]>)"
                    + "|(?<tag></?[A-Za-z_][\\w:.-]*|/?>|<\\?[\\w:-]+|\\?>)"
                    + "|(?<attribute>[A-Za-z_][\\w:.-]*(?==))"
                    + "|(?<string>\"[^\"]*\"|'[^']*')",
            Pattern.DOTALL);
    private static final Pattern JSON = Pattern.compile(
            "(?<attribute>\"(?:\\\\.|[^\"\\\\])*\"(?=\\s*:))"
                    + "|(?<string>\"(?:\\\\.|[^\"\\\\])*\")"
                    + "|(?<number>-?\\b\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?\\b)"
                    + "|(?<keyword>\\b(?:true|false|null)\\b)");
    private static final Pattern PROPERTIES = Pattern.compile(
            "(?m)(?<comment>^\\s*[#!][^\\n]*)|(?<attribute>^\\s*[^=:#!\\s][^=:\\n]*(?=[=:]))");
    private static final Pattern YAML = Pattern.compile(
            "(?m)(?<comment>#[^\\n]*)|(?<attribute>^\\s*-?\\s*[A-Za-z0-9_.\"'-]+(?=\\s*:))"
                    + "|(?<string>\"(?:\\\\.|[^\"\\\\])*\"|'[^']*')|(?<number>\\b\\d+(?:\\.\\d+)?\\b)"
                    + "|(?<keyword>\\b(?:true|false|null|yes|no)\\b)");

    private XWikiCodeHighlighter() {
    }

    /** Escaped XHTML for the code, with spans around recognised tokens. Unknown languages are only escaped. */
    static String highlight(String code, String language) {
        String text = code == null ? "" : code;
        String lang = language == null ? "" : language.trim().toLowerCase(Locale.ROOT);
        return switch (lang) {
            case "xml", "html", "xhtml", "svg", "xsl", "xslt", "wsdl", "pom", "htm", "vue" -> tokens(text, MARKUP, Set.of(), false);
            case "json", "json5", "jsonc" -> tokens(text, JSON, Set.of(), false);
            case "properties", "ini", "conf", "cfg", "toml" -> tokens(text, PROPERTIES, Set.of(), false);
            case "yaml", "yml" -> tokens(text, YAML, Set.of(), false);
            case "sql", "plsql", "mysql", "postgresql", "oracle", "tsql" -> tokens(text, GENERIC, SQL_KEYWORDS, true);
            case "bash", "sh", "shell", "zsh", "console" -> tokens(text, GENERIC, SHELL_KEYWORDS, false);
            case "", "none", "text", "plain", "txt", "nohighlight" -> escape(text);
            default -> tokens(text, GENERIC, C_LIKE_KEYWORDS, false);
        };
    }

    private static String tokens(String text, Pattern pattern, Set<String> keywords, boolean ignoreCase) {
        StringBuilder out = new StringBuilder(text.length() + 64);
        Matcher matcher = pattern.matcher(text);
        int last = 0;
        while (matcher.find()) {
            String css = tokenClass(text, matcher, keywords, ignoreCase, pattern == GENERIC);
            if (css == null) continue;
            out.append(escape(text.substring(last, matcher.start())));
            out.append("<span class=\"").append(css).append("\">")
                    .append(escape(matcher.group())).append("</span>");
            last = matcher.end();
        }
        out.append(escape(text.substring(last)));
        return out.toString();
    }

    private static String tokenClass(String text, Matcher matcher, Set<String> keywords, boolean ignoreCase,
                                     boolean generic) {
        String[] groups = {"comment", "cdata", "string", "number", "annotation", "tag", "attribute", "keyword", "word"};
        for (String group : groups) {
            String value;
            try {
                value = matcher.group(group);
            } catch (IllegalArgumentException absent) {
                continue;
            }
            if (value == null) continue;
            if (group.equals("comment") && generic && !commentAllowed(text, matcher.start(), keywords, value)) return null;
            if (group.equals("word")) {
                String word = ignoreCase ? value.toLowerCase(Locale.ROOT) : value;
                return keywords.contains(word) ? "code-keyword" : null;
            }
            return switch (group) {
                case "comment", "cdata" -> "code-comment";
                case "string" -> "code-string";
                case "number" -> "code-number";
                case "annotation" -> "code-annotation";
                case "tag", "keyword" -> "code-keyword";
                default -> "code-attribute";
            };
        }
        return null;
    }

    /** "#" starts a comment only in shell-like languages, "--" only in SQL; other languages use "//" and block comments. */
    private static boolean commentAllowed(String text, int start, Set<String> keywords, String comment) {
        if (comment.startsWith("#")) {
            return keywords == SHELL_KEYWORDS || keywords == C_LIKE_KEYWORDS && startsLine(text, start);
        }
        if (comment.startsWith("--")) return keywords == SQL_KEYWORDS;
        return keywords != SHELL_KEYWORDS;
    }

    /** In C-like code a "#" comment is only accepted at the start of a line (Python, Ruby, preprocessor lines). */
    private static boolean startsLine(String text, int start) {
        int lineStart = start;
        while (lineStart > 0 && text.charAt(lineStart - 1) != '\n') lineStart--;
        return text.substring(lineStart, start).isBlank();
    }

    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
