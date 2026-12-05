package com.pilipala.marcomovie;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** 与 MXboxS-Webhtv-Mobile 兼容的 HLS 去广告规则配置（编译、缓存、启用禁用覆盖）。 */
public final class HlsRuleConfig {

    /** 外部规则文件为空时，自动启用的内置默认规则。 */
    private static final String DEFAULT_RULES_JSON = "{\n"
            + "  \"schemaVersion\": 2,\n"
            + "  \"packageId\": \"marcomovie-builtin-hls-default\",\n"
            + "  \"version\": 1,\n"
            + "  \"rules\": [\n"
            + "    {\n"
            + "      \"id\": \"hls-ad-url-keywords\",\n"
            + "      \"name\": \"广告 URL 关键字自动识别（内置）\",\n"
            + "      \"version\": 1,\n"
            + "      \"enabledByDefault\": true,\n"
            + "      \"enabled\": true,\n"
            + "      \"playlistHostSuffixes\": [],\n"
            + "      \"playlistHostRegex\": [],\n"
            + "      \"hostSuffixes\": [],\n"
            + "      \"segmentUrlRegex\": [\n"
            + "        \"(?i)(^|[?&_\\\\-])(ad|ads|advert|advertisement|commercial|spot|promo|preroll|pre-roll|midroll|mid-roll|postroll|post-roll|bumper|trailer|break)[\\\\?&_\\\\-]\",\n"
            + "        \"(?i)\\\\b(ad|ads|adspot|advert|commercial|spot|promo|preroll|midroll|postroll)\\\\b\"\n"
            + "      ],\n"
            + "      \"minDuration\": 1.0,\n"
            + "      \"maxDuration\": 60.0,\n"
            + "      \"requireDiscontinuity\": false,\n"
            + "      \"requireCrossDomain\": false,\n"
            + "      \"minimumSignals\": 2\n"
            + "    },\n"
            + "    {\n"
            + "      \"id\": \"hls-ad-short-discontinuity\",\n"
            + "      \"name\": \"短时长 + 不连续标记广告（内置）\",\n"
            + "      \"version\": 1,\n"
            + "      \"enabledByDefault\": true,\n"
            + "      \"enabled\": true,\n"
            + "      \"playlistHostSuffixes\": [],\n"
            + "      \"playlistHostRegex\": [],\n"
            + "      \"hostSuffixes\": [],\n"
            + "      \"segmentUrlRegex\": [],\n"
            + "      \"minDuration\": 1.0,\n"
            + "      \"maxDuration\": 15.0,\n"
            + "      \"requireDiscontinuity\": true,\n"
            + "      \"requireCrossDomain\": false,\n"
            + "      \"minimumSignals\": 2\n"
            + "    },\n"
            + "    {\n"
            + "      \"id\": \"hls-ad-cross-domain-short\",\n"
            + "      \"name\": \"跨域短时长广告分段（内置）\",\n"
            + "      \"version\": 1,\n"
            + "      \"enabledByDefault\": true,\n"
            + "      \"enabled\": true,\n"
            + "      \"playlistHostSuffixes\": [],\n"
            + "      \"playlistHostRegex\": [],\n"
            + "      \"hostSuffixes\": [],\n"
            + "      \"segmentUrlRegex\": [],\n"
            + "      \"minDuration\": 1.0,\n"
            + "      \"maxDuration\": 30.0,\n"
            + "      \"requireDiscontinuity\": false,\n"
            + "      \"requireCrossDomain\": true,\n"
            + "      \"minimumSignals\": 2\n"
            + "    },\n"
            + "    {\n"
            + "      \"id\": \"hls-ad-known-domains\",\n"
            + "      \"name\": \"已知广告服务器域名（内置）\",\n"
            + "      \"version\": 1,\n"
            + "      \"enabledByDefault\": true,\n"
            + "      \"enabled\": true,\n"
            + "      \"playlistHostSuffixes\": [],\n"
            + "      \"playlistHostRegex\": [],\n"
            + "      \"hostSuffixes\": [\n"
            + "        \"googlevideo.com\",\n"
            + "        \"googlesyndication.com\",\n"
            + "        \"doubleclick.net\",\n"
            + "        \"adnxs.com\",\n"
            + "        \"rubiconproject.com\",\n"
            + "        \"openx.net\",\n"
            + "        \"pubmatic.com\",\n"
            + "        \"indexww.com\",\n"
            + "        \"spotx.tv\",\n"
            + "        \"tremorhub.com\",\n"
            + "        \"brightcove.com\",\n"
            + "        \"jwplatform.com\",\n"
            + "        \"flowplayer.org\",\n"
            + "        \"kaltura.com\",\n"
            + "        \"akamaized.net\",\n"
            + "        \"cloudfront.net\"\n"
            + "      ],\n"
            + "      \"segmentUrlRegex\": [\n"
            + "        \"(?i)\\\\b(ad|ads|advert|commercial|spot|promo|preroll|midroll|postroll)\\\\b\"\n"
            + "      ],\n"
            + "      \"minDuration\": 1.0,\n"
            + "      \"maxDuration\": 60.0,\n"
            + "      \"requireDiscontinuity\": false,\n"
            + "      \"requireCrossDomain\": true,\n"
            + "      \"minimumSignals\": 2\n"
            + "    }\n"
            + "  ]\n"
            + "}";

    private static final String PREFS_NAME = "marcomovie_hls_ad_rules";
    private static final String KEY_DISABLED_RULE = "disabled_rule_";

    private static volatile List<HlsManifestCleaner.Rule> compiled;
    private static volatile boolean initialized;

    private HlsRuleConfig() {}

    /** 初始化并编译规则（应在有 Context 时调用一次，如 Application.onCreate）。 */
    public static synchronized void init(Context ctx) {
        if (initialized) {
            return;
        }
        initialized = true;
        compiled = compileRules(loadRulesJson(ctx));
    }

    public static synchronized List<HlsManifestCleaner.Rule> getRules() {
        if (!initialized) {
            return List.of();
        }
        return compiled;
    }

    public static synchronized void clearCache() {
        compiled = null;
        initialized = false;
    }

    /** 是否启用指定规则（SharedPreferences 覆盖）。 */
    public static boolean isRuleEnabled(Context ctx, HlsAdRule rule) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String key = KEY_DISABLED_RULE + rule.getId();
        boolean disabledByUser = prefs.getBoolean(key, false);
        return rule.isEnabled() && rule.isEnabledByDefault() && !disabledByUser;
    }

    /** 禁用/启用指定规则（持久化到 SharedPreferences）。 */
    public static void setRuleEnabled(Context ctx, HlsAdRule rule, boolean enabled) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String key = KEY_DISABLED_RULE + rule.getId();
        prefs.edit().putBoolean(key, !enabled).apply();
        clearCache();
        init(ctx);
    }

    private static String loadRulesJson(Context ctx) {
        HlsRulePackage pkg = BuiltinHlsRuleLoader.getPackage(ctx);
        List<HlsAdRule> rules = pkg.getRules();
        if (rules == null || rules.isEmpty()) {
            return DEFAULT_RULES_JSON;
        }
        // 将 HlsRulePackage 的 rules 重新序列化为 JSON 字符串，供统一编译路径处理
        // 这里直接返回一个包含规则列表的 JSON，兼容 HlsAdRule 反序列化
        return packageToJson(pkg);
    }

    private static String packageToJson(HlsRulePackage pkg) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"schemaVersion\":2,\"packageId\":\"");
        sb.append(escape(pkg.getPackageId()));
        sb.append("\",\"version\":");
        sb.append(pkg.getVersion());
        sb.append(",\"rules\":[");
        boolean first = true;
        for (HlsAdRule rule : pkg.getRules()) {
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"id\":\"").append(escape(rule.getId())).append("\",");
            sb.append("\"name\":\"").append(escape(rule.getName())).append("\",");
            sb.append("\"version\":").append(rule.getVersion()).append(",");
            sb.append("\"enabledByDefault\":").append(rule.isEnabledByDefault()).append(",");
            sb.append("\"playlistHostSuffixes\":").append(listJson(rule.getPlaylistHostSuffixes())).append(",");
            sb.append("\"playlistHostRegex\":").append(listJson(rule.getPlaylistHostRegex())).append(",");
            sb.append("\"hostSuffixes\":").append(listJson(rule.getHostSuffixes())).append(",");
            sb.append("\"segmentUrlRegex\":").append(listJson(rule.getSegmentUrlRegex())).append(",");
            if (rule.getMinDuration() != null && rule.getMaxDuration() != null) {
                sb.append("\"minDuration\":").append(rule.getMinDuration()).append(",");
                sb.append("\"maxDuration\":").append(rule.getMaxDuration()).append(",");
            }
            sb.append("\"requireDiscontinuity\":").append(rule.isRequireDiscontinuity()).append(",");
            sb.append("\"requireCrossDomain\":").append(rule.isRequireCrossDomain()).append(",");
            sb.append("\"minimumSignals\":").append(rule.getMinimumSignals()).append(",");
            sb.append("\"enabled\":").append(rule.isEnabled()).append("}");
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String listJson(List<String> list) {
        if (list == null || list.isEmpty()) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(escape(list.get(i))).append('"');
        }
        sb.append(']');
        return sb.toString();
    }

    private static List<HlsManifestCleaner.Rule> compileRules(String json) {
        HlsRulePackage pkg = HlsRulePackage.parse(json);
        List<HlsAdRule> rules = pkg.getRules();
        if (rules == null || rules.isEmpty()) {
            return List.of();
        }
        List<HlsManifestCleaner.Rule> out = new ArrayList<>();
        for (HlsAdRule rule : rules) {
            try {
                out.add(rule.compile());
            } catch (Exception ignored) {
                // 跳过无效规则，保持播放可用
            }
        }
        return Collections.unmodifiableList(out);
    }
}
