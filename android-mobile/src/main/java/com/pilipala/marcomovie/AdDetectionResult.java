package com.pilipala.marcomovie;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AI 广告检测结果（借鉴 MXboxS-Webhtv-Mobile 的 AdDetectionResult）。
 *
 * 由 {@link AdEngineAIService} 调用 LLM 分析 m3u8 切片证据后生成。确认后经
 * {@link AdDetectionResult#toHlsRuleJson} 固化为一条 {@link AdEngineRule} 入库，
 * 供 HLS 切片清洗（{@code HlsStreamProxy} → {@code AdEngineManifestCleaner}）使用。
 */
public final class AdDetectionResult {
    /** 0.0 ~ 1.0 置信度。 */
    private final double confidence;
    /** 建议加入 host 黑名单的域名片段（→ hostSuffixes）。 */
    private final List<String> hostsBlacklist;
    /** 命中即视为广告的 URL 正则（→ segmentUrlRegex）。 */
    private final List<String> regexPatterns;
    /** 命中即视为正片的保护正则（HLS 清洗层暂不支持，仅展示/留存）。 */
    private final List<String> excludePatterns;
    /** AI 分析理由（展示给用户）。 */
    private final String reasoning;
    /** 非空表示分析失败，errorMessage 为原因。 */
    private final String errorMessage;

    private AdDetectionResult(
            double confidence,
            List<String> hosts,
            List<String> regex,
            List<String> exclude,
            String reasoning,
            String errorMessage) {
        this.confidence = confidence;
        this.hostsBlacklist = hosts == null ? Collections.emptyList() : hosts;
        this.regexPatterns = regex == null ? Collections.emptyList() : regex;
        this.excludePatterns = exclude == null ? Collections.emptyList() : exclude;
        this.reasoning = reasoning == null ? "" : reasoning;
        this.errorMessage = errorMessage;
    }

    public static AdDetectionResult error(String message) {
        return new AdDetectionResult(0.0, null, null, null, "", message);
    }

    /** 由 AI 服务解析出的各字段直接构造（非 error）。 */
    public static AdDetectionResult parseFromParts(
            double confidence,
            List<String> hosts,
            List<String> regex,
            List<String> exclude,
            String reasoning,
            String errorMessage) {
        return new AdDetectionResult(
                confidence,
                hosts,
                regex,
                exclude,
                reasoning,
                errorMessage);
    }

    public boolean isError() {
        return errorMessage != null;
    }

    public String getErrorMessage() {
        return errorMessage == null ? "" : errorMessage;
    }

    public boolean isEmpty() {
        return hostsBlacklist.isEmpty() && regexPatterns.isEmpty() && excludePatterns.isEmpty();
    }

    public double getConfidence() {
        return confidence;
    }

    public List<String> getHostsBlacklist() {
        return hostsBlacklist;
    }

    public List<String> getRegexPatterns() {
        return regexPatterns;
    }

    public List<String> getExcludePatterns() {
        return excludePatterns;
    }

    public String getReasoning() {
        return reasoning;
    }

    /**
     * 把 AI 结果固化为一条 HLS 去广告规则的 JSON（schemaVersion 2，兼容 {@link AdEngineRule}）。
     *
     * @param siteKey  站点 key（用于生成唯一 id 与命名）
     * @return AdEngineRule 的 JSON 字符串；若结果无效（无可落地信号）返回空串
     */
    public String toHlsRuleJson(String siteKey) {
        if (isError() || isEmpty()) return "";
        String safeSite = siteKey == null ? "unknown" : siteKey;
        String id = "ai-" + safeSite + "-" + System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"id\":\"").append(esc(id)).append("\",");
        sb.append("\"name\":\"").append(esc("AI 去广·" + safeSite)).append("\",");
        sb.append("\"version\":1,");
        sb.append("\"enabledByDefault\":true,");
        sb.append("\"playlistHostSuffixes\":[],");
        sb.append("\"playlistHostRegex\":[],");
        sb.append("\"hostSuffixes\":").append(listJson(hostsBlacklist)).append(",");
        sb.append("\"segmentUrlRegex\":").append(listJson(regexPatterns)).append(",");
        sb.append("\"minDuration\":1.0,");
        sb.append("\"maxDuration\":60.0,");
        sb.append("\"requireDiscontinuity\":false,");
        sb.append("\"requireCrossDomain\":false,");
        sb.append("\"minimumSignals\":1,");
        sb.append("\"enabled\":true");
        sb.append('}');
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String listJson(List<String> list) {
        if (list == null || list.isEmpty()) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(esc(list.get(i))).append('"');
        }
        sb.append(']');
        return sb.toString();
    }

    /** 供 UI 展示的一句话摘要。 */
    public String toSummary() {
        if (isError()) return getErrorMessage();
        return "confidence="
                + String.format("%.2f", confidence)
                + " hosts="
                + (hostsBlacklist.isEmpty() ? "—" : String.valueOf(hostsBlacklist.size()))
                + " regex="
                + (regexPatterns.isEmpty() ? "—" : String.valueOf(regexPatterns.size()))
                + " exclude="
                + (excludePatterns.isEmpty() ? "—" : String.valueOf(excludePatterns.size()));
    }
}
