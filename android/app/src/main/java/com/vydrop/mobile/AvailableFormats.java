package com.vydrop.mobile;

import org.json.*;
import java.util.*;

/** Derives selectable pairs from advertised streams, without inventing a resolution or a size. */
final class AvailableFormats {
    record Stream(String id, int edge, String codec, String language, boolean video,
                  boolean audio, long bytes, double rate, boolean nativeCodec) {}
    record Choice(String id, int edge, String codec, String language, long bytes, boolean convert) {}
    record Caption(String code, boolean automatic) {}
    final List<Stream> streams = new ArrayList<>();
    final List<Caption> captions = new ArrayList<>();
    final double duration;

    AvailableFormats(JSONObject source) {
        duration = source.optDouble("duration", 0);
        JSONArray formats = source.optJSONArray("formats");
        for (int i = 0; formats != null && i < formats.length(); i++) {
            JSONObject item = formats.optJSONObject(i);
            if (item == null || item.optBoolean("has_drm") || "mhtml".equals(item.optString("protocol"))) continue;
            String id = item.optString("format_id");
            if (!DownloadSpec.validId(id)) continue;
            String vc = codec(item, "vcodec"), ac = codec(item, "acodec");
            int h = item.optInt("height"), w = item.optInt("width");
            int edge = h > 0 && w > 0 ? Math.min(w,h) : Math.max(w,h);
            boolean video = !vc.isEmpty() && edge > 0 && edge <= 32768;
            boolean audio = !ac.isEmpty();
            if (!video && !audio) continue;
            String lang = item.isNull("language") ? "" : item.optString("language");
            double rate = item.optDouble("tbr", item.optDouble(audio && !video ? "abr" : "vbr", 0));
            long bytes = item.optLong("filesize");
            if (bytes <= 0) bytes = item.optLong("filesize_approx");
            if (bytes <= 0 && rate > 0 && duration > 0) bytes = Math.round(rate * 125 * duration);
            String codec = video ? vc : ac;
            streams.add(new Stream(id, edge, codec.split("\\.")[0].toUpperCase(Locale.ROOT),
                    DownloadSpec.code(lang) ? lang : "", video, audio, Math.max(0, bytes), rate,
                    video ? vc.startsWith("avc") || vc.startsWith("h264") : ac.startsWith("mp4a") || ac.equals("aac")));
        }
        for (boolean automatic : new boolean[]{false, true}) {
            JSONObject group = source.optJSONObject(automatic ? "automatic_captions" : "subtitles");
            if (group == null) continue;
            for (Iterator<String> it = group.keys(); it.hasNext();) {
                String code = it.next();
                if (!DownloadSpec.code(code) || code.equals("live_chat")) continue;
                JSONArray tracks = group.optJSONArray(code);
                for (int i=0; tracks != null && i<tracks.length(); i++) {
                    JSONObject track = tracks.optJSONObject(i);
                    if (track != null && Arrays.asList("srt","vtt","ass","ttml").contains(track.optString("ext"))) {
                        captions.add(new Caption(code, automatic));
                        break;
                    }
                }
            }
        }
        captions.sort(Comparator.comparing(Caption::code).thenComparing(Caption::automatic));
    }

    private static String codec(JSONObject item, String field) {
        String value = item.optString(field, "");
        return value.equals("none") || value.equals("null") || value.equals("unknown") ? "" : value;
    }

    List<Choice> choices(DownloadOption option) {
        Map<String, Stream> tracks = new LinkedHashMap<>();
        Map<String, Stream> combined = new LinkedHashMap<>();
        Map<Integer, Stream> pictures = new TreeMap<>(Comparator.reverseOrder());
        for (Stream stream : streams) {
            if (stream.audio && !stream.video) tracks.merge(stream.language, stream, AvailableFormats::prefer);
            if (stream.video && !stream.audio) pictures.merge(stream.edge, stream, AvailableFormats::prefer);
            if (stream.video && stream.audio) combined.merge(stream.edge + "|" + stream.language, stream, AvailableFormats::prefer);
        }
        if (option.audio != null) {
            for (Stream s : combined.values()) tracks.putIfAbsent(s.language, s);
            List<Choice> result = new ArrayList<>();
            for (Stream s : tracks.values())
                result.add(new Choice(s.id, 0, s.codec, s.language, s.bytes, s.video ||
                        (option == DownloadOption.MP3 ? !s.codec.equals("MP3") : !s.nativeCodec)));
            return result;
        }
        Map<String, Choice> result = new LinkedHashMap<>();
        for (Stream s : combined.values())
            result.put(s.edge + "|" + s.language, new Choice(s.id, s.edge, s.codec, s.language, s.bytes, !s.nativeCodec));
        for (Stream v : pictures.values()) {
            if (tracks.isEmpty() && combined.isEmpty())
                result.put(v.id, new Choice(v.id,v.edge,v.codec,"",v.bytes,!v.nativeCodec));
            for (Stream a : tracks.values()) {
                long bytes = v.bytes > 0 && a.bytes > 0 && v.bytes < Long.MAX_VALUE - a.bytes ? v.bytes + a.bytes : 0;
                String key = v.edge + "|" + a.language;
                Choice pair = new Choice(v.id + "+" + a.id, v.edge, v.codec, a.language, bytes, !v.nativeCodec || !a.nativeCodec);
                if (!result.containsKey(key) || result.get(key).convert && !pair.convert) result.put(key, pair);
            }
        }
        ArrayList<Choice> list = new ArrayList<>(result.values());
        list.sort(Comparator.comparingInt(Choice::edge).reversed().thenComparing(Choice::language));
        return list;
    }

    private static Stream prefer(Stream a, Stream b) {
        if (a.nativeCodec != b.nativeCodec) return a.nativeCodec ? a : b;
        return a.rate > b.rate ? a : b;
    }
}
