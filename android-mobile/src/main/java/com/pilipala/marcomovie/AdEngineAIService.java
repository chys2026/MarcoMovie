package com.pilipala.marcomovie;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 智能去广服务（借鉴 MXboxS-Webhtv-Mobile 的 AiAdDetectionService）。
 *
 * 把"广告识别"作为一个 AI 场景接入 {@link AiAssistantService} 的 BYOK LLM 通道：
 * 依据站点/线路/URL 特征 + m3u8 切片证据生成去广规则建议（{@link AdDetectionResult}），
 * 经用户确认后固化为 {@link AdEngineRule} 入库，后续 HLS 切片清洗即可命中。
 *
 * AI 只负责生成规则建议；真正删除广告分片由 {@link AdEngineManifestCleaner} 按
 * {@link AdEngineConfig} 规则完成，且 AI 结果必须经用户确认才入库。
 */
public final class AdEngineAIService {

    /** 借鉴 MXboxS 的 m3u8 切片证据分析提示词（严格 JSON 输出）。 */
    private static final String SYSTEM_PROMPT =
            "You are an ad detection expert for video streams. Analyze the given m3u8 segment list "
            + "and output ad-blocking rule suggestions as strict JSON.\n"
            + "\n"
            + "Ad signals (priority order):\n"
            + "1. #EXT-X-DISCONTINUITY + cross-domain segments = high confidence ad boundary\n"
            + "2. Cross-domain segments with ad/ads/adv/adservice/preroll/midroll in domain/path\n"
            + "3. Consecutive cross-domain segments with total duration 5-60 seconds (typical ad length)\n"
            + "4. Paths containing /ad/ /ads/ /preroll/ /midroll/ /commercial/\n"
            + "\n"
            + "Output ONLY strict JSON, no markdown, no explanation. Format:\n"
            + "{\"confidence\":0.0,\"hostsBlacklist\":[\"domain fragments\"],\"regexPatterns\":[\"ad URL regex\"],\"excludePatterns\":[\"content protection regex\"],\"reasoning\":\"brief analysis\"}\n"
            + "\n"
            + "Design rules:\n"
            + "- hostsBlacklist: be specific to avoid false positives\n"
            + "- regexPatterns: escape special chars, avoid over-matching\n"
            + "- excludePatterns: protect known content URLs\n"
            + "- confidence 0.0-1.0; below 0.5 means insufficient evidence, needs human review\n"
            + "- If no clear ad signals (no DISCONTINUITY, no cross-domain, no keywords), confidence should be below 0.3";

    private AdEngineAIService() {}

    /** AI 去广是否可用：手机端 + 开关开启 + LLM 已配置。 */
    public static boolean isEnabled(MainActivity a) {
        if (a == null || a.isTvDevice()) return false;
        if (!a.mobilePrefs().getBoolean(Prefs.AD_AI_DETECTION, false)) return false;
        return AiAssistantService.isConfigured(a);
    }

    /**
     * 分析 m3u8 证据并生成去广规则建议。
     *
     * @param m3u8Evidence m3u8 切片摘要文本；为空时仅凭 URL 特征分析（置信度应偏低）
     * @return 解析后的结果；配置缺失/调用失败/格式错误时返回 {@link AdDetectionResult#error(String)}
     */
    public static AdDetectionResult analyze(
            MainActivity a,
            String siteKey,
            String siteName,
            String lineName,
            String epName,
            String urlHost,
            String urlPath,
            String m3u8Evidence) {
        if (a == null) return AdDetectionResult.error("Context is null");
        if (!AiAssistantService.isConfigured(a)) {
            return AdDetectionResult.error("Please configure AI endpoint and API key first");
        }
        try {
            String user = buildUserPrompt(siteKey, siteName, lineName, epName, urlHost, urlPath, m3u8Evidence);
            String raw = AiAssistantService.chatCompletion(a, SYSTEM_PROMPT, user, 1024);
            if (raw == null || raw.trim().isEmpty()) {
                return AdDetectionResult.error("AI returned empty response");
            }
            JSONObject obj = AiAssistantService.extractJsonObject(raw);
            if (obj == null) return AdDetectionResult.error("AI output format error (not JSON)");
            return parse(obj);
        } catch (Throwable t) {
            return AdDetectionResult.error("AI analysis failed: " + t.getMessage());
        }
    }

    private static String buildUserPrompt(
            String siteKey, String siteName, String lineName, String epName,
            String urlHost, String urlPath, String m3u8Evidence) {
        StringBuilder sb = new StringBuilder();
        sb.append("输入数据：\n");
        sb.append("- 站点：").append(safe(siteKey)).append(" (").append(safe(siteName)).append(")\n");
        sb.append("- 线路：").append(safe(lineName)).append("\n");
        sb.append("- 集名：").append(safe(epName)).append("\n");
        sb.append("- 主内容域名：").append(safe(urlHost)).append("\n");
        sb.append("- 主内容路径：").append(safe(urlPath)).append("\n");
        sb.append("\nm3u8 切片证据：\n");
        if (!TextUtils.isEmpty(m3u8Evidence)) {
            sb.append(m3u8Evidence);
        } else {
            sb.append("（未能解析到 m3u8 切片，仅凭 URL 特征分析，请谨慎判断，无明显证据时 confidence 应偏低）");
        }
        return sb.toString();
    }

    private static AdDetectionResult parse(JSONObject obj) {
        double confidence = clamp01(obj.optDouble("confidence", 0.0));
        String reasoning = obj.optString("reasoning", "");
        AdDetectionResult r =
                AdDetectionResult.parseFromParts(
                        confidence,
                        readStringArray(obj, "hostsBlacklist"),
                        readStringArray(obj, "regexPatterns"),
                        readStringArray(obj, "excludePatterns"),
                        reasoning,
                        null);
        return r;
    }

    private static List<String> readStringArray(JSONObject obj, String key) {
        JSONArray arr = obj.optJSONArray(key);
        if (arr == null) return new ArrayList<>();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, "");
            if (!TextUtils.isEmpty(v)) out.add(v);
        }
        return out;
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
