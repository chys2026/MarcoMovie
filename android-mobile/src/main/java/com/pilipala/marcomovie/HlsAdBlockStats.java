package com.pilipala.marcomovie;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * HLS 广告拦截统计（对应 MXbox AdBlockStatsStore / AdBlockLog）。
 * 记录拦截次数、时长、规则命中统计。
 */
public final class HlsAdBlockStats {

    private static final String PREFS_NAME = "marcomovie_hls_ad_stats";
    private static final String KEY_TOTAL_BLOCKED = "total_blocked";
    private static final String KEY_TOTAL_DURATION = "total_duration_sec";
    private static final String KEY_RULE_HITS = "rule_hits";
    private static final String KEY_LAST_RESET = "last_reset_timestamp";

    private static final Gson GSON = new Gson();
    private static final Type MAP_TYPE = new TypeToken<Map<String, Long>>() {}.getType();

    private HlsAdBlockStats() {}

    /** 记录一次拦截。 */
    public static void recordBlock(Context ctx, String ruleId, double durationSec) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putLong(KEY_TOTAL_BLOCKED, prefs.getLong(KEY_TOTAL_BLOCKED, 0) + 1)
                .putLong(KEY_TOTAL_DURATION, (long) (prefs.getLong(KEY_TOTAL_DURATION, 0) + durationSec))
                .apply();

        // 更新规则命中统计
        Map<String, Long> hits = getRuleHits(ctx);
        hits.put(ruleId, hits.getOrDefault(ruleId, 0L) + 1);
        saveRuleHits(ctx, hits);
    }

    /** 获取总拦截次数。 */
    public static long getTotalBlocked(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getLong(KEY_TOTAL_BLOCKED, 0);
    }

    /** 获取总拦截时长（秒）。 */
    public static long getTotalDuration(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getLong(KEY_TOTAL_DURATION, 0);
    }

    /** 获取规则命中统计。 */
    public static Map<String, Long> getRuleHits(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_RULE_HITS, "{}");
        try {
            Map<String, Long> map = GSON.fromJson(json, MAP_TYPE);
            return map != null ? map : Collections.emptyMap();
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private static void saveRuleHits(Context ctx, Map<String, Long> hits) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_RULE_HITS, GSON.toJson(hits)).apply();
    }

    /** 获取上次重置时间戳。 */
    public static long getLastReset(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getLong(KEY_LAST_RESET, 0);
    }

    /** 重置所有统计。 */
    public static void reset(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putLong(KEY_TOTAL_BLOCKED, 0)
                .putLong(KEY_TOTAL_DURATION, 0)
                .putString(KEY_RULE_HITS, "{}")
                .putLong(KEY_LAST_RESET, System.currentTimeMillis())
                .apply();
    }

    /** 获取统计摘要字符串（用于 UI 显示）。 */
    public static String getSummary(Context ctx) {
        long blocked = getTotalBlocked(ctx);
        long duration = getTotalDuration(ctx);
        Map<String, Long> hits = getRuleHits(ctx);
        StringBuilder sb = new StringBuilder();
        sb.append("总拦截: ").append(blocked).append(" 个分段\n");
        sb.append("总时长: ").append(formatDuration(duration)).append("\n");
        if (!hits.isEmpty()) {
            sb.append("规则命中:\n");
            for (Map.Entry<String, Long> e : hits.entrySet()) {
                sb.append("  ").append(e.getKey()).append(": ").append(e.getValue()).append(" 次\n");
            }
        }
        return sb.toString();
    }

    private static String formatDuration(long seconds) {
        if (seconds < 60) return seconds + " 秒";
        if (seconds < 3600) return (seconds / 60) + " 分 " + (seconds % 60) + " 秒";
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        return h + " 小时 " + m + " 分";
    }
}
