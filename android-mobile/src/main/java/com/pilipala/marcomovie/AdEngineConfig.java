package com.pilipala.marcomovie;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** 与 MXboxS-Webhtv-Mobile 兼容的 HLS 去广告规则配置（编译、缓存、启用禁用覆盖、用户规则合并、统计）。 */
public final class AdEngineConfig {

    /** 外部规则文件为空时，自动启用的内置默认规则。 */
    private static final String DEFAULT_RULES_JSON = "{\n"
            + "  \"schemaVersion\": 2,\n"
            + "  \"packageId\": \"marcomovie-builtin-hls-default\",\n"
            + "  \"version\": 1,\n"
            + "  \"rules\": [\n"
            + "    {\n"
            + "      \"id\": \"adengine-url-keywords\",\n"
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
            + "      \"id\": \"adengine-short-discontinuity\",\n"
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
            + "      \"id\": \"adengine-cross-domain-short\",\n"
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
            + "      \"id\": \"adengine-known-domains\",\n"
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

    private static volatile List<AdEngineManifestCleaner.Rule> compiled;
    private static volatile boolean initialized;

    private AdEngineConfig() {}

    /** 初始化并编译规则（应在有 Context 时调用一次，如 Application.onCreate）。 */
    public static synchronized void init(Context ctx) {
        if (initialized) {
            return;
        }
        initialized = true;
        compiled = compileRules(loadMergedRulesJson(ctx));
    }

    public static synchronized List<AdEngineManifestCleaner.Rule> getRules() {
        if (!initialized) {
            return Collections.emptyList();
        }
        return compiled;
    }

    public static synchronized void clearCache() {
        compiled = null;
        initialized = false;
    }

    /** 是否启用指定规则（用户规则优先，其次 SharedPreferences 覆盖，最后默认值）。 */
    public static boolean isRuleEnabled(Context ctx, AdEngineRule rule) {
        // 1. 用户规则存储优先
        if (AdEngineRuleStore.isRuleEnabled(ctx, rule.getId())) {
            return true;
        }
        if (AdEngineRuleStore.getEnabledRuleIds(ctx).contains(rule.getId())) {
            // 用户明确禁用了
            return false;
        }
        // 2. 兼容旧的 SharedPreferences 方式
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String key = KEY_DISABLED_RULE + rule.getId();
        boolean disabledByUser = prefs.getBoolean(key, false);
        // 3. 默认：enabled && enabledByDefault
        return rule.isEnabled() && rule.isEnabledByDefault() && !disabledByUser;
    }

    /** 禁用/启用指定规则（持久化到用户规则存储）。 */
    public static void setRuleEnabled(Context ctx, AdEngineRule rule, boolean enabled) {
        AdEngineRuleStore.toggleRuleEnabled(ctx, rule.getId());
        // 兼容旧存储
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String key = KEY_DISABLED_RULE + rule.getId();
        prefs.edit().putBoolean(key, !enabled).apply();
        clearCache();
        init(ctx);
    }

    /** 获取所有规则的启用状态（用于 UI 显示）。 */
    public static List<RuleStatus> getAllRuleStatuses(Context ctx) {
        // 合并内置规则 + assets 规则 + 用户规则
        List<AdEngineRule> allRules = getAllRules(ctx);
        List<RuleStatus> statuses = new ArrayList<>();
        for (AdEngineRule rule : allRules) {
            boolean enabled = isRuleEnabled(ctx, rule);
            boolean userDefined = AdEngineRuleStore.getUserRules(ctx).stream()
                    .anyMatch(r -> r.getId().equals(rule.getId()));
            statuses.add(new RuleStatus(rule, enabled, userDefined));
        }
        return statuses;
    }

    /** 规则状态数据类（用于 UI）。 */
    public static final class RuleStatus {
        public final AdEngineRule rule;
        public final boolean enabled;
        public final boolean userDefined;

        public RuleStatus(AdEngineRule rule, boolean enabled, boolean userDefined) {
            this.rule = rule;
            this.enabled = enabled;
            this.userDefined = userDefined;
        }
    }

    private static String loadMergedRulesJson(Context ctx) {
        // 1. 加载 assets 规则包
        AdEngineRulePackage pkg = AdEngineRuleLoader.getPackage(ctx);
        List<AdEngineRule> baseRules = pkg.getRules();

        // 2. 加载用户自定义规则
        List<AdEngineRule> userRules = AdEngineRuleStore.getUserRules(ctx);

        // 3. 合并：用户规则优先（同 ID 覆盖），然后 assets 规则，最后内置默认
        List<AdEngineRule> merged = new ArrayList<>();

        // 先加内置默认规则（作为基础）
        AdEngineRulePackage defaultPkg = AdEngineRulePackage.parse(DEFAULT_RULES_JSON);
        if (defaultPkg.getRules() != null) {
            merged.addAll(defaultPkg.getRules());
        }

        // 再加 assets 规则（覆盖同 ID）
        if (baseRules != null) {
            for (AdEngineRule r : baseRules) {
                removeById(merged, r.getId());
                merged.add(r);
            }
        }

        // 最后加用户规则（最高优先级，覆盖同 ID）
        if (userRules != null) {
            for (AdEngineRule r : userRules) {
                removeById(merged, r.getId());
                merged.add(r);
            }
        }

        // 序列化为 JSON
        return rulesToJson(merged);
    }

    private static void removeById(List<AdEngineRule> list, String id) {
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).getId().equals(id)) {
                list.remove(i);
            }
        }
    }

    private static String rulesToJson(List<AdEngineRule> rules) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"schemaVersion\":2,\"packageId\":\"marcomovie-merged\",\"version\":1,\"rules\":[");
        boolean first = true;
        for (AdEngineRule rule : rules) {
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

    private static List<AdEngineManifestCleaner.Rule> compileRules(String json) {
        AdEngineRulePackage pkg = AdEngineRulePackage.parse(json);
        List<AdEngineRule> rules = pkg.getRules();
        if (rules == null || rules.isEmpty()) {
            return Collections.emptyList();
        }
        List<AdEngineManifestCleaner.Rule> out = new ArrayList<>();
        for (AdEngineRule rule : rules) {
            if (!isRuleEnabledForCompile(rule)) continue;
            try {
                out.add(rule.compile());
            } catch (Exception ignored) {
                // 跳过无效规则，保持播放可用
            }
        }
        return Collections.unmodifiableList(out);
    }

    // 编译时使用简化的启用判断（避免循环依赖 Context）
    private static boolean isRuleEnabledForCompile(AdEngineRule rule) {
        return rule.isEnabled() && rule.isEnabledByDefault();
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

    /** 获取所有规则（内置 + assets + 用户），用于 UI 显示。 */
    public static List<AdEngineRule> getAllRules(Context ctx) {
        List<AdEngineRule> all = new ArrayList<>();
        // 内置默认
        AdEngineRulePackage defaultPkg = AdEngineRulePackage.parse(DEFAULT_RULES_JSON);
        if (defaultPkg.getRules() != null) all.addAll(defaultPkg.getRules());
        // Assets
        AdEngineRulePackage pkg = AdEngineRuleLoader.getPackage(ctx);
        if (pkg.getRules() != null) {
            for (AdEngineRule r : pkg.getRules()) {
                removeById(all, r.getId());
                all.add(r);
            }
        }
        // 用户
        List<AdEngineRule> userRules = AdEngineRuleStore.getUserRules(ctx);
        if (userRules != null) {
            for (AdEngineRule r : userRules) {
                removeById(all, r.getId());
                all.add(r);
            }
        }
        return all;
    }
}
