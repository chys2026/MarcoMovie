package com.pilipala.marcomovie;

import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.List;

/** 与 MXboxS-Webhtv-Mobile 兼容的单条 HLS 去广告规则（schemaVersion 2 字段）。 */
public class AdEngineRule {

    @SerializedName("id")
    private String id;
    @SerializedName("name")
    private String name;
    @SerializedName("version")
    private int version;
    @SerializedName("enabledByDefault")
    private boolean enabledByDefault;
    @SerializedName("playlistHostSuffixes")
    private List<String> playlistHostSuffixes;
    @SerializedName("playlistHostRegex")
    private List<String> playlistHostRegex;
    @SerializedName("hostSuffixes")
    private List<String> hostSuffixes;
    @SerializedName("segmentUrlRegex")
    private List<String> segmentUrlRegex;
    @SerializedName("minDuration")
    private Double minDuration;
    @SerializedName("maxDuration")
    private Double maxDuration;
    @SerializedName("requireDiscontinuity")
    private boolean requireDiscontinuity;
    @SerializedName("requireCrossDomain")
    private boolean requireCrossDomain;
    @SerializedName("minimumSignals")
    private int minimumSignals;
    @SerializedName("enabled")
    private Boolean enabled;

    public String getId() {
        return id == null ? "" : id;
    }

    public String getName() {
        return name == null ? "" : name;
    }

    public int getVersion() {
        return version;
    }

    public boolean isEnabledByDefault() {
        return enabledByDefault;
    }

    public boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    public List<String> getPlaylistHostSuffixes() {
        return playlistHostSuffixes == null ? Collections.emptyList() : playlistHostSuffixes;
    }

    public List<String> getPlaylistHostRegex() {
        return playlistHostRegex == null ? Collections.emptyList() : playlistHostRegex;
    }

    public List<String> getHostSuffixes() {
        return hostSuffixes == null ? Collections.emptyList() : hostSuffixes;
    }

    public List<String> getSegmentUrlRegex() {
        return segmentUrlRegex == null ? Collections.emptyList() : segmentUrlRegex;
    }

    public Double getMinDuration() {
        return minDuration;
    }

    public Double getMaxDuration() {
        return maxDuration;
    }

    public boolean isRequireDiscontinuity() {
        return requireDiscontinuity;
    }

    public boolean isRequireCrossDomain() {
        return requireCrossDomain;
    }

    public int getMinimumSignals() {
        return minimumSignals;
    }

    /**
     * 编译为 AdEngineManifestCleaner 可用的 Rule，并在编译前进行全部字段验证。
     * 任何非法字段均抛出 IllegalArgumentException，由调用方捕获并跳过。
     */
    public AdEngineManifestCleaner.Rule compile() {
        if (getId().isEmpty()) {
            throw new IllegalArgumentException("Missing HLS rule id");
        }
        if (!validStrings(getPlaylistHostSuffixes()) && !validStrings(getPlaylistHostRegex())) {
            throw new IllegalArgumentException("Missing playlist host scope");
        }
        if (!getHostSuffixes().isEmpty() && !validStrings(getHostSuffixes())) {
            throw new IllegalArgumentException("Invalid segment host");
        }
        if (getSegmentUrlRegex().stream().anyMatch(v -> v == null || v.isBlank())) {
            throw new IllegalArgumentException("Empty HLS regex");
        }
        if ((minDuration == null) != (maxDuration == null)) {
            throw new IllegalArgumentException("Incomplete duration range");
        }
        if (minDuration != null) {
            if (!Double.isFinite(minDuration) || !Double.isFinite(maxDuration)
                    || minDuration < 0 || maxDuration < minDuration) {
                throw new IllegalArgumentException("Invalid duration range");
            }
        }
        int signals = signalCount();
        if (signals == 0 || minimumSignals <= 0 || minimumSignals > signals) {
            throw new IllegalArgumentException("Invalid minimum signals");
        }

        AdEngineManifestCleaner.Rule.Builder builder = AdEngineManifestCleaner.Rule.builder()
                .id(getId())
                .playlistHostSuffixes(getPlaylistHostSuffixes())
                .playlistHostPatterns(getPlaylistHostRegex())
                .hostSuffixes(getHostSuffixes())
                .segmentUrlPatterns(getSegmentUrlRegex())
                .requireDiscontinuity(requireDiscontinuity)
                .requireCrossDomain(requireCrossDomain)
                .minimumSignals(minimumSignals);
        if (minDuration != null && maxDuration != null) {
            builder.durationRange(minDuration, maxDuration);
        }
        return builder.build();
    }

    private int signalCount() {
        int count = 0;
        if (!getHostSuffixes().isEmpty()) count++;
        if (!getSegmentUrlRegex().isEmpty()) count++;
        if (minDuration != null && maxDuration != null) count++;
        if (requireDiscontinuity) count++;
        if (requireCrossDomain) count++;
        return count;
    }

    private static boolean validStrings(List<String> values) {
        return values != null && !values.isEmpty()
                && values.stream().allMatch(v -> v != null && !v.isBlank());
    }
}
