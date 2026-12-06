package com.pilipala.marcomovie;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * HLS 广告规则用户存储（对应 MXbox UserAdRuleStore / ImportedAdRuleCandidateStore）。
 * 使用 SharedPreferences 持久化，支持导入/导出 JSON。
 */
public final class AdEngineRuleStore {

    private static final String PREFS_NAME = "marcomovie_hls_ad_rules";
    private static final String KEY_USER_RULES = "user_hls_rules";
    private static final String KEY_ENABLED = "user_hls_rules_enabled";

    private static final int MAX_RULES = 64;
    private static final Gson GSON = new Gson();
    private static final Type RULE_LIST_TYPE = new TypeToken<List<AdEngineRule>>() {}.getType();

    private AdEngineRuleStore() {}

    /** 获取用户启用/禁用的规则 ID 列表。 */
    public static List<String> getEnabledRuleIds(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_ENABLED, "[]");
        try {
            return GSON.fromJson(json, RULE_LIST_TYPE);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** 设置用户启用/禁用的规则 ID 列表。 */
    public static void setEnabledRuleIds(Context ctx, List<String> ids) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_ENABLED, GSON.toJson(ids)).apply();
    }

    /** 切换单条规则的启用状态。 */
    public static void toggleRuleEnabled(Context ctx, String ruleId) {
        List<String> ids = getEnabledRuleIds(ctx);
        if (ids.contains(ruleId)) {
            ids.remove(ruleId);
        } else {
            ids.add(ruleId);
        }
        setEnabledRuleIds(ctx, ids);
    }

    /** 检查规则是否被用户启用。 */
    public static boolean isRuleEnabled(Context ctx, String ruleId) {
        return getEnabledRuleIds(ctx).contains(ruleId);
    }

    /** 获取用户自定义规则列表（JSON 字符串）。 */
    public static String getUserRulesJson(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_USER_RULES, "");
    }

    /** 设置用户自定义规则列表（JSON 字符串）。 */
    public static void setUserRulesJson(Context ctx, String json) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        // 验证 JSON 格式
        if (!TextUtils.isEmpty(json)) {
            try {
                List<AdEngineRule> rules = GSON.fromJson(json, RULE_LIST_TYPE);
                if (rules != null && rules.size() > MAX_RULES) {
                    throw new IllegalArgumentException("规则数量超过限制: " + MAX_RULES);
                }
            } catch (Exception e) {
                throw new IllegalArgumentException("无效的规则 JSON: " + e.getMessage());
            }
        }
        prefs.edit().putString(KEY_USER_RULES, json).apply();
    }

    /** 解析用户规则为 AdEngineRule 列表。 */
    public static List<AdEngineRule> getUserRules(Context ctx) {
        String json = getUserRulesJson(ctx);
        if (TextUtils.isEmpty(json)) return Collections.emptyList();
        try {
            List<AdEngineRule> rules = GSON.fromJson(json, RULE_LIST_TYPE);
            return rules != null ? rules : Collections.emptyList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /** 清空用户规则。 */
    public static void clearUserRules(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(KEY_USER_RULES).remove(KEY_ENABLED).apply();
    }

    /** 导出所有规则（内置 + 用户）为 JSON。 */
    public static String exportAllRules(Context ctx) {
        // 这里可以扩展为包含内置规则和用户规则的完整包
        String userJson = getUserRulesJson(ctx);
        return userJson;
    }

    /** 从 JSON 导入用户规则。 */
    public static void importUserRules(Context ctx, String json) {
        setUserRulesJson(ctx, json);
    }

    /**
     * 追加/替换单条用户规则（用于 AI 去广结果入库）。
     *
     * @param ruleJson 一条 AdEngineRule 的 JSON（{@code AdDetectionResult.toHlsRuleJson} 产物）
     * @return 入库后的规则 id；规则为空或超上限时返回空串
     */
    public static String addUserRuleFromJson(Context ctx, String ruleJson) {
        if (TextUtils.isEmpty(ruleJson)) return "";
        AdEngineRule rule;
        try {
            rule = GSON.fromJson(ruleJson, AdEngineRule.class);
        } catch (Exception e) {
            return "";
        }
        if (rule == null || TextUtils.isEmpty(rule.getId())) return "";

        List<AdEngineRule> rules = new ArrayList<>(getUserRules(ctx));
        int replacedIndex = -1;
        for (int i = 0; i < rules.size(); i++) {
            if (rule.getId().equals(rules.get(i).getId())) {
                replacedIndex = i;
                break;
            }
        }
        if (replacedIndex >= 0) {
            rules.set(replacedIndex, rule);
        } else {
            if (rules.size() >= MAX_RULES) return "";
            rules.add(rule);
        }
        setUserRulesJson(ctx, GSON.toJson(rules));
        // 让 AdEngineConfig 重新编译，HLS 切片清洗立即生效
        AdEngineConfig.clearCache();
        AdEngineConfig.init(ctx);
        return rule.getId();
    }
}
