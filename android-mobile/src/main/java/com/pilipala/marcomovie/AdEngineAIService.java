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
            "你是视频广告特征识别专家。根据用户反馈的 m3u8 切片列表，分析可能的广告片段，输出去广规则建议。\n"
            + "\n"
            + "广告特征（优先级递减）：\n"
            + "1. #EXT-X-DISCONTINUITY 标记 + 前后切片跨域，高置信度广告边界\n"
            + "2. 切片域名与主内容域不同（跨域）且含 ad/ads/adv/adservice/preroll/midroll 等\n"
            + "3. 连续跨域切片 + 时长累计 5-60 秒（典型广告时长）\n"
            + "4. 路径含 /ad/ /ads/ /preroll/ /midroll/ /commercial/ 等广告相关段\n"
            + "\n"
            + "输出要求：只返回严格 JSON，不要 Markdown、不要解释。格式：\n"
            + "{\"confidence\":0.0,\"hostsBlacklist\":[\"域名片段\"],\"regexPatterns\":[\"广告URL正则\"],\"excludePatterns\":[\"正片保护正则\"],\"reasoning\":\"简短分析理由\"}\n"
            + "\n"
            + "规则设计原则：\n"
            + "- hostsBlacklist 越具体越好，避免误伤正常域名\n"
            + "- regexPatterns 命中即视为广告，需转义特殊字符，避免匹配过宽\n"
            + "- excludePatterns 命中即视为正片，用于保护已知正片 URL\n"
            + "- confidence 取 0.0-1.0，低于 0.5 时在 reasoning 中说明证据不足，建议人工审核\n"
            + "- 若无明显广告特征（无 DISCONTINUITY、无跨域、无关键词），confidence 应低于 0.3";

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
        if (a == null) return AdDetectionResult.error("上下文为空");
        if (!AiAssistantService.isConfigured(a)) {
            return AdDetectionResult.error("请先在 AI 配置中填写可用的端点与 API key");
        }
        try {
            String user = buildUserPrompt(siteKey, siteName, lineName, epName, urlHost, urlPath, m3u8Evidence);
            String raw = AiAssistantService.chatCompletion(a, SYSTEM_PROMPT, user, 1024);
            JSONObject obj = AiAssistantService.extractJsonObject(raw);
            if (obj == null) return AdDetectionResult.error("AI 输出格式错误（非 JSON）");
            return parse(obj);
        } catch (Throwable t) {
            return AdDetectionResult.error("AI 分析失败：" + t.getMessage());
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
