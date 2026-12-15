package dev.h2apk;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Html {
    private static final String VIEWPORT = "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">";
    private static final Pattern HAS = Pattern.compile("<meta[^>]+name\\s*=\\s*[\"']?viewport", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEAD = Pattern.compile("<head(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML = Pattern.compile("<html(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOCTYPE = Pattern.compile("^\\s*<!doctype[^>]*>", Pattern.CASE_INSENSITIVE);

    private Html() {
    }

    static String prepare(String src) {
        if (HAS.matcher(src).find()) {
            return src;
        }
        Matcher m = HEAD.matcher(src);
        if (m.find()) {
            return src.substring(0, m.end()) + VIEWPORT + src.substring(m.end());
        }
        m = HTML.matcher(src);
        if (m.find()) {
            return src.substring(0, m.end()) + VIEWPORT + src.substring(m.end());
        }
        m = DOCTYPE.matcher(src);
        if (m.find()) {
            return src.substring(0, m.end()) + VIEWPORT + src.substring(m.end());
        }
        return VIEWPORT + src;
    }
}
