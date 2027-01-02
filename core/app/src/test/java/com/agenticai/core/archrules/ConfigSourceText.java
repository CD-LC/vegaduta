package com.agenticai.core.archrules;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Text parsing of Java and placeholder syntax for {@link ConfigSourceModel}. */
final class ConfigSourceText {

    private static final Pattern COMMENTS_AND_STRINGS =
            Pattern.compile(
                    "\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n"
                            + "])*\"|'(?:\\\\.|[^'\\\\\\n"
                            + "])+'|//[^\\n"
                            + "]*|/\\*[\\s\\S]*?\\*/");

    private ConfigSourceText() {}

    /** A Java literal initialiser as a property value, or null when it is not a plain literal. */
    static String literal(String expr) {
        String e = expr.trim();
        if (e.matches("\"(?:[^\"\\\\]|\\\\.)*\"(?:\\s*\\+\\s*\"(?:[^\"\\\\]|\\\\.)*\")*")) {
            StringBuilder sb = new StringBuilder();
            Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(e);
            while (m.find()) {
                sb.append(unescape(m.group(1)));
            }
            return sb.toString();
        }
        if (e.matches("-?[\\d_]+(\\.\\d+)?[LlDdFf]?")) {
            return e.replace("_", "").replaceAll("[LlDdFf]$", "");
        }
        return e.equals("true") || e.equals("false") ? e : null;
    }

    // ----------------------------------------------------------------------------------------------- helpers
    static String strip(String src) {
        Matcher m = COMMENTS_AND_STRINGS.matcher(src);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String g = m.group();
            m.appendReplacement(
                    out,
                    Matcher.quoteReplacement(g.startsWith("//") || g.startsWith("/*") ? " " : g));
        }
        m.appendTail(out);
        return out.toString();
    }

    static int topLevelColon(String s) {
        int depth = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
            } else if (ch == ':' && depth == 0) {
                return i;
            }
        }
        return -1;
    }

    static int matching(String s, int open, char o, char c) {
        if (open < 0 || open >= s.length()) {
            return -1;
        }
        int depth = 0;
        boolean inString = false;
        for (int i = open; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (inString) {
                if (ch == '\\') {
                    i++;
                } else if (ch == '"') {
                    inString = false;
                }
                continue;
            }
            if (ch == '"') {
                inString = true;
            } else if (ch == o) {
                depth++;
            } else if (ch == c && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    static List<String> splitTopLevel(String s) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        boolean inString = false;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (inString) {
                cur.append(ch);
                if (ch == '\\' && i + 1 < s.length()) {
                    cur.append(s.charAt(++i));
                } else if (ch == '"') {
                    inString = false;
                }
                continue;
            }
            if (ch == '"') {
                inString = true;
            } else if (ch == '(' || ch == '<' || ch == '{') {
                depth++;
            } else if (ch == ')' || ch == '>' || ch == '}') {
                depth--;
            } else if (ch == ',' && depth == 0) {
                parts.add(cur.toString());
                cur.setLength(0);
                continue;
            }
            cur.append(ch);
        }
        if (!cur.toString().isBlank()) {
            parts.add(cur.toString());
        }
        return parts;
    }

    static String kebab(String camel) {
        return camel.replaceAll("(?<!^)(?=[A-Z])", "-").toLowerCase();
    }

    static String unquote(String s) {
        String t = s.trim();
        return t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"")
                ? unescape(t.substring(1, t.length() - 1))
                : t;
    }

    static String unescape(String s) {
        if (s.indexOf('\\') < 0) {
            return s;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch != '\\' || i + 1 >= s.length()) {
                out.append(ch);
                continue;
            }
            char n = s.charAt(++i);
            switch (n) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'r' -> out.append('\r');
                case 'u' -> {
                    if (i + 4 < s.length()) {
                        out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                }
                default -> out.append(n);
            }
        }
        return out.toString();
    }
}
