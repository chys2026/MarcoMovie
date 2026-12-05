package com.pilipala.marcomovie;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 与 MXboxS-Webhtv-Mobile 兼容的 HLS 去广告规则引擎。
 * 规则文件：assets/rules/hls_rules.json（schemaVersion 2）
 *
 * 广告识别信号（任意命中即计入 signals，达 minimumSignals 则清理该分段）：
 *   1. hostSuffixes / segmentUrlRegex —— 分段 URL 主机或路径匹配
 *   2. minDuration / maxDuration —— 分段时长区间（秒）
 *   3. requireDiscontinuity —— 分段前是否有 #EXT-X-DISCONTINUITY
 *   4. requireCrossDomain —— 分段主机与播放列表主机是否不同
 *
 * playlistHostSuffixes / playlistHostRegex 为空时，匹配所有播放列表。
 */
public final class HlsAdRuleSet {

    private static final Gson GSON = new Gson();
    private static final String ASSET_PATH = "rules/hls_rules.json";

    private final List<Rule> rules = new ArrayList<>();
    private boolean loaded = false;

    private HlsAdRuleSet() {}

    /** 从 Assets 加载规则集。 */
    public static HlsAdRuleSet load(android.content.Context ctx) {
        try {
            InputStream is = ctx.getAssets().open(ASSET_PATH);
            String json = readFully(is);
            is.close();
            return fromJson(json);
        } catch (Exception e) {
            HlsAdRuleSet empty = new HlsAdRuleSet();
            empty.loaded = false;
            return empty;
        }
    }

    /** 从 JSON 字符串构建规则集（无需 Context）。 */
    public static HlsAdRuleSet fromJson(String json) {
        HlsAdRuleSet set = new HlsAdRuleSet();
        try {
            set.parse(json);
            set.loaded = true;
        } catch (Exception ignored) {
            set.loaded = false;
        }
        return set;
    }

    public boolean isLoaded() {
        return loaded;
    }

    public int ruleCount() {
        return rules.size();
    }

    /** 对单个播放列表文本应用规则清理，返回清理后的文本。 */
    public String cleanPlaylist(String playlistText, String playlistUrl) {
        if (!loaded || rules.isEmpty() || playlistText == null || playlistText.isEmpty()) {
            return playlistText;
        }
        List<String> lines = new ArrayList<>();
        for (String line : playlistText.split("\n", -1)) {
            lines.add(line);
        }
        List<String> cleaned = cleanPlaylistLines(lines, playlistUrl);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cleaned.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(cleaned.get(i));
        }
        return sb.toString();
    }

    /** 对行列表应用规则清理，返回清理后的行列表。 */
    public List<String> cleanPlaylistLines(List<String> lines, String playlistUrl) {
        if (!loaded || rules.isEmpty() || lines == null || lines.isEmpty()) {
            return lines;
        }
        List<String> copy = new ArrayList<>(lines);
        String playlistHost = extractHost(playlistUrl);

        // 预筛选：哪些规则作用于当前播放列表
        List<Rule> matched = new ArrayList<>();
        for (Rule r : rules) {
            if (!r.enabled || !r.enabledByDefault) continue;
            if (!matchesPlaylistHost(r, playlistHost)) continue;
            matched.add(r);
        }
        if (matched.isEmpty()) return copy;

        // 预处理：为每个分段行收集上下文（时长、是否紧邻 DISCONTINUITY）
        int n = copy.size();
        double[] durations = new double[n];
        boolean[] hasDiscontinuity = new boolean[n];
        boolean[] isSegment = new boolean[n];

        double lastDuration = 0.0;
        boolean discontinuityPending = false;
        for (int i = 0; i < n; i++) {
            String line = copy.get(i);
            if (line.startsWith("#")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("#EXTINF:")) {
                    String durStr = trimmed.substring("#EXTINF:".length()).split(",", 2)[0].trim();
                    try {
                        lastDuration = Double.parseDouble(durStr);
                    } catch (Exception ignored) {
                        lastDuration = 0.0;
                    }
                } else if (trimmed.equals("#EXT-X-DISCONTINUITY")
                        || trimmed.startsWith("#EXT-X-DISCONTINUITY:")) {
                    discontinuityPending = true;
                }
                hasDiscontinuity[i] = discontinuityPending;
            } else {
                isSegment[i] = true;
                durations[i] = lastDuration;
                hasDiscontinuity[i] = discontinuityPending;
                lastDuration = 0.0;
                discontinuityPending = false;
            }
        }

        boolean[] remove = new boolean[n];
        for (Rule r : matched) {
            int signals = 0;
            boolean[] ruleRemove = new boolean[n];
            for (int i = 0; i < n; i++) {
                if (!isSegment[i]) continue;
                String segmentUrl = copy.get(i);
                String segHost = extractHost(segmentUrl);

                // 信号 1：主机后缀 / 路径正则
                boolean sigUrl = false;
                for (String s : r.hostSuffixes) {
                    if (!segHost.isEmpty() && (segHost.equals(s) || segHost.endsWith("." + s))) {
                        sigUrl = true;
                        break;
                    }
                }
                if (!sigUrl) {
                    for (String pat : r.segmentUrlRegex) {
                        try {
                            if (Pattern.compile(pat).matcher(segmentUrl).find()) {
                                sigUrl = true;
                                break;
                            }
                        } catch (Exception ignored) {}
                    }
                }

                // 信号 2：时长区间
                boolean sigDuration = true;
                if (r.minDuration > 0.0 && durations[i] < r.minDuration) sigDuration = false;
                if (r.maxDuration > 0.0 && durations[i] > r.maxDuration) sigDuration = false;

                // 信号 3：是否紧邻 DISCONTINUITY
                boolean sigDiscontinuity = !r.requireDiscontinuity || hasDiscontinuity[i];

                // 信号 4：是否跨域
                boolean sigCrossDomain = !r.requireCrossDomain
                        || segHost.isEmpty()
                        || !segHost.equals(playlistHost);

                if (sigUrl && sigDuration && sigDiscontinuity && sigCrossDomain) {
                    ruleRemove[i] = true;
                    signals++;
                }
            }
            if (signals >= r.minimumSignals) {
                for (int i = 0; i < n; i++) {
                    if (ruleRemove[i]) remove[i] = true;
                }
            }
        }

        // 把被标记移除的分段及其紧邻前置的 #EXTINF 行一并移除，避免孤立标签
        boolean[] finalRemove = remove.clone();
        for (int i = 0; i < n; i++) {
            if (remove[i] && isSegment[i]) {
                int j = i - 1;
                while (j >= 0 && copy.get(j).startsWith("#")) {
                    String t = copy.get(j).trim();
                    if (t.startsWith("#EXTINF:") || t.equals("#EXT-X-DISCONTINUITY")
                            || t.startsWith("#EXT-X-DISCONTINUITY:")) {
                        finalRemove[j] = true;
                        j--;
                    } else {
                        break;
                    }
                }
            }
        }

        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!finalRemove[i]) out.add(copy.get(i));
        }
        return out;
    }

    private boolean matchesPlaylistHost(Rule r, String playlistHost) {
        // playlistHost 为空或规则未限定主机时，匹配所有播放列表
        if (r.playlistHostSuffixes.isEmpty() && r.playlistHostRegex.isEmpty()) {
            return true;
        }
        if (playlistHost == null || playlistHost.isEmpty()) return false;
        for (String s : r.playlistHostSuffixes) {
            if (playlistHost.equals(s) || playlistHost.endsWith("." + s)) return true;
        }
        for (String pat : r.playlistHostRegex) {
            try {
                if (Pattern.compile(pat).matcher(playlistHost).matches()) return true;
            } catch (Exception ignored) {}
        }
        return false;
    }

    private static String extractHost(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            int schemeEnd = url.indexOf("://");
            if (schemeEnd < 0) return "";
            int restStart = schemeEnd + 3;
            int pathStart = url.indexOf('/', restStart);
            int end = (pathStart < 0) ? url.length() : pathStart;
            String authority = url.substring(restStart, end);
            int at = authority.indexOf('@');
            if (at >= 0) authority = authority.substring(at + 1);
            int colon = authority.indexOf(':');
            if (colon >= 0) authority = authority.substring(0, colon);
            return authority.toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String readFully(InputStream is) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        char[] buf = new char[8192];
        int n;
        while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        return sb.toString();
    }

    /* ---------------- JSON 解析 ---------------- */

    private void parse(String json) {
        if (json == null || json.isEmpty()) return;
        try {
            JsonElement el = JsonParser.parseString(json);
            JsonObject root = el.getAsJsonObject();
            int schema = root.has("schemaVersion") ? root.get("schemaVersion").getAsInt() : 0;
            if (schema != 2) return;
            JsonArray arr = root.getAsJsonArray("rules");
            if (arr == null) return;
            for (JsonElement e : arr) {
                Rule r = parseRule(e.getAsJsonObject());
                if (r != null) rules.add(r);
            }
        } catch (Exception ignored) {}
    }

    private Rule parseRule(JsonObject o) {
        Rule r = new Rule();
        r.id = optString(o, "id", "");
        r.name = optString(o, "name", "");
        r.version = optInt(o, "version", 1);
        r.enabledByDefault = optBool(o, "enabledByDefault", true);
        r.enabled = optBool(o, "enabled", true);
        r.playlistHostSuffixes = optStringList(o, "playlistHostSuffixes");
        r.playlistHostRegex = optStringList(o, "playlistHostRegex");
        r.hostSuffixes = optStringList(o, "hostSuffixes");
        r.segmentUrlRegex = optStringList(o, "segmentUrlRegex");
        r.minDuration = optDouble(o, "minDuration", 0.0);
        r.maxDuration = optDouble(o, "maxDuration", 0.0);
        r.requireDiscontinuity = optBool(o, "requireDiscontinuity", false);
        r.requireCrossDomain = optBool(o, "requireCrossDomain", false);
        r.minimumSignals = optInt(o, "minimumSignals", 1);
        return r;
    }

    private static String optString(JsonObject o, String k, String def) {
        if (!o.has(k)) return def;
        JsonElement e = o.get(k);
        if (e == null || e.isJsonNull()) return def;
        return e.getAsString();
    }

    private static int optInt(JsonObject o, String k, int def) {
        if (!o.has(k)) return def;
        JsonElement e = o.get(k);
        if (e == null || e.isJsonNull() || !e.isJsonPrimitive()) return def;
        try {
            return e.getAsInt();
        } catch (Exception ignored) {
            return def;
        }
    }

    private static double optDouble(JsonObject o, String k, double def) {
        if (!o.has(k)) return def;
        JsonElement e = o.get(k);
        if (e == null || e.isJsonNull() || !e.isJsonPrimitive()) return def;
        try {
            return e.getAsDouble();
        } catch (Exception ignored) {
            return def;
        }
    }

    private static boolean optBool(JsonObject o, String k, boolean def) {
        if (!o.has(k)) return def;
        JsonElement e = o.get(k);
        if (e == null || e.isJsonNull()) return def;
        return e.getAsBoolean();
    }

    private static List<String> optStringList(JsonObject o, String k) {
        List<String> out = new ArrayList<>();
        if (!o.has(k)) return out;
        JsonElement e = o.get(k);
        if (e == null || e.isJsonNull() || !e.isJsonArray()) return out;
        for (JsonElement item : e.getAsJsonArray()) {
            if (!item.isJsonNull()) out.add(item.getAsString());
        }
        return out;
    }

    /* ---------------- 规则数据类 ---------------- */

    public static final class Rule {
        public String id;
        public String name;
        public int version;
        public boolean enabledByDefault;
        public boolean enabled;
        public List<String> playlistHostSuffixes = new ArrayList<>();
        public List<String> playlistHostRegex = new ArrayList<>();
        public List<String> hostSuffixes = new ArrayList<>();
        public List<String> segmentUrlRegex = new ArrayList<>();
        public double minDuration;
        public double maxDuration;
        public boolean requireDiscontinuity;
        public boolean requireCrossDomain;
        public int minimumSignals;
    }
}
