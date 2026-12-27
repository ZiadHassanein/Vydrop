package com.vydrop.mobile;

import java.net.URI;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** The user confirms a bounded set of independent transfers before any job is enqueued. */
final class BatchDraft {
    static final int MAX_ROWS = 100, MAX_SELECTED = 25;
    record Source(String url, String title) {}
    record Job(String url, DownloadOption option) {}

    static List<Source> pasted(CharSequence text) {
        List<Source> result = new ArrayList<>();
        List<String> urls = ShareLink.links(text);
        if (urls.size() > MAX_ROWS) throw new IllegalArgumentException("Too many links");
        for (String url : urls) {
            URI uri = URI.create(url);
            String path = uri.getPath();
            String last = path == null ? "" : path.substring(path.lastIndexOf('/') + 1);
            result.add(new Source(url, uri.getHost() + (last.isEmpty() ? "" : " · " + title(last))));
        }
        return result;
    }

    static List<Source> playlist(JSONObject info) {
        Map<String, Source> items = new LinkedHashMap<>();
        JSONArray entries = info.optJSONArray("entries");
        for (int i = 0; entries != null && i < Math.min(MAX_ROWS, entries.length()); i++) {
            JSONObject item = entries.optJSONObject(i);
            if (item == null || item.optBoolean("is_live") || item.optBoolean("is_upcoming")
                    || item.optBoolean("has_drm") || "is_live".equals(item.optString("live_status"))
                    || "is_upcoming".equals(item.optString("live_status"))) continue;
            String availability = item.optString("availability", "");
            if (!availability.isEmpty() && !"public".equals(availability) && !"unlisted".equals(availability))
                continue;
            String url = null;
            for (String field : new String[]{"webpage_url", "url", "original_url"}) {
                String candidate = item.optString(field);
                String parsed = ShareLink.parse(candidate);
                if (parsed != null && candidate.equals(parsed)) { url = parsed; break; }
            }
            String id = item.optString("id");
            if (url == null && "Youtube".equalsIgnoreCase(item.optString("ie_key"))
                    && id.matches("[A-Za-z0-9_-]{11}")) url = "https://www.youtube.com/watch?v=" + id;
            if (url == null) continue;
            String name = title(item.optString("title", ""));
            if (name.isEmpty()) name = URI.create(url).getHost();
            items.putIfAbsent(url, new Source(url, name));
        }
        return new ArrayList<>(items.values());
    }

    private static String title(String name) {
        return name.replaceAll("[\\p{Cntrl}\\p{Cf}]+", " ").trim();
    }

    static DownloadOption choice(Source item, DownloadOption requested) {
        DownloadOption original = DirectTransfer.original(item.url());
        if (original == null || requested.audio != null) return requested;
        if (original.audio != null) return original;
        return requested.height > 0 ? DownloadOption.QUICK : requested;
    }
}
