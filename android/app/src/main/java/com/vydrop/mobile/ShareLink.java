package com.vydrop.mobile;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ShareLink {
    private static final Pattern URL = Pattern.compile("https?://[^\\s\\p{Z}<>\\x22]+", Pattern.CASE_INSENSITIVE);
    static String parse(CharSequence text) {
        if (text == null || text.length() > 32768) return null;
        Matcher matches = URL.matcher(text);
        if (!matches.find()) return null;
        String url = matches.group().replaceFirst("[.,!،。]+$", "");
        if (matches.find() || url.length() > 4000) return null;
        long excess = url.chars().filter(c -> c == ')').count() - url.chars().filter(c -> c == '(').count();
        int end = url.length();
        while (excess-- > 0 && url.charAt(end - 1) == ')') end--;
        try {
            URI uri = URI.create(url.substring(0, end));
            String ascii = uri.toASCIIString();
            return ascii.length() <= 4000 && uri.getHost() != null && uri.getRawUserInfo() == null ? ascii : null;
        } catch (IllegalArgumentException invalid) { return null; }
    }
}
