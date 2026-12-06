package com.pilipala.marcomovie;

import java.math.BigInteger;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 与 MXboxS-Webhtv-Mobile 兼容的 HLS 清单纯文本去广告清理器（Java 8 兼容）。
 * 网络获取和 URI 代理重写保持在该类之外。
 */
public final class AdEngineManifestCleaner {

    private static final double MAX_REMOVAL_RATIO = 0.35;
    private static final double MAX_REMOVED_DURATION_SEC = 90;
    private static final int MAX_MANIFEST_CHARS = 2 * 1024 * 1024;
    private static final int MAX_MANIFEST_LINES = 20_000;
    private static final int MAX_REGEX_COUNT = 32;
    private static final int MAX_REGEX_LENGTH = 512;

    private AdEngineManifestCleaner() {}

    /**
     * 清理 HLS 播放列表文本。
     *
     * @return Result 包含清理后的文本、是否变更、是否降级、移除统计等
     */
    public static Result clean(String baseUrl, String manifest, List<Rule> rules) {
        if (manifest == null || rules == null || rules.isEmpty()
                || !manifest.trim().startsWith("#EXTM3U")) {
            return Result.unchanged(manifest);
        }
        if (manifest.length() > MAX_MANIFEST_CHARS || lineCount(manifest) > MAX_MANIFEST_LINES) {
            return Result.fallback(manifest);
        }
        if (manifest.contains("#EXT-X-BYTERANGE")) {
            return Result.fallback(manifest);
        }
        if (manifest.contains("#EXT-X-SKIP:") || manifest.contains("#EXT-X-PART:")
                || manifest.contains("#EXT-X-PRELOAD-HINT:")) {
            return Result.fallback(manifest);
        }
        try {
            List<Node> nodes = parse(manifest);
            int segmentCount = 0;
            int removedCount = 0;
            double mediaOffsetSec = 0;
            double removedDurationSec = 0;
            Map<String, Long> ruleCounts = new LinkedHashMap<String, Long>();
            List<RemovedSegment> removedSegments = new ArrayList<RemovedSegment>();
            for (Node node : nodes) {
                if (!(node instanceof Segment)) {
                    continue;
                }
                Segment segment = (Segment) node;
                segmentCount++;
                Rule matchedRule = matchRule(baseUrl, segment, rules);
                if (matchedRule != null) {
                    segment.removed = true;
                    segment.matchedRuleId = matchedRule.id;
                    removedCount++;
                    removedDurationSec += segment.durationSec;
                    Long prev = ruleCounts.get(matchedRule.id);
                    ruleCounts.put(matchedRule.id, prev == null ? 1L : prev + 1);
                    URI resolved = URI.create(baseUrl).resolve(segment.uri);
                    String host = resolved.getHost() == null ? "" : resolved.getHost();
                    removedSegments.add(new RemovedSegment(host, matchedRule.id,
                            mediaOffsetSec, segment.durationSec));
                }
                mediaOffsetSec += segment.durationSec;
            }
            if (removedCount == 0) {
                return Result.unchanged(manifest);
            }
            if (segmentCount == 0 || removedCount == segmentCount
                    || (double) removedCount / segmentCount > MAX_REMOVAL_RATIO
                    || removedDurationSec > MAX_REMOVED_DURATION_SEC) {
                return Result.fallback(manifest);
            }
            int mediaSequenceIncrement = 0;
            int discontinuitySequenceIncrement = 0;
            if (!manifest.contains("#EXT-X-ENDLIST")) {
                boolean retainedSeen = false;
                for (Node node : nodes) {
                    if (!(node instanceof Segment)) {
                        continue;
                    }
                    Segment segment = (Segment) node;
                    if (segment.removed) {
                        if (retainedSeen) {
                            return Result.fallback(manifest);
                        }
                        mediaSequenceIncrement++;
                        if (segment.discontinuityBefore) {
                            discontinuitySequenceIncrement++;
                        }
                    } else {
                        retainedSeen = true;
                    }
                }
                if (mediaSequenceIncrement > 0 && !manifest.contains("#EXT-X-MEDIA-SEQUENCE:")) {
                    return Result.fallback(manifest);
                }
                if (discontinuitySequenceIncrement > 0
                        && !manifest.contains("#EXT-X-DISCONTINUITY-SEQUENCE:")) {
                    return Result.fallback(manifest);
                }
            }
            return new Result(render(nodes, manifest.endsWith("\n"),
                    mediaSequenceIncrement, discontinuitySequenceIncrement),
                    true, false, removedCount, removedDurationSec,
                    Collections.unmodifiableMap(ruleCounts),
                    Collections.unmodifiableList(removedSegments));
        } catch (RuntimeException e) {
            return Result.fallback(manifest);
        }
    }

    private static int lineCount(String value) {
        int count = 1;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    private static List<Node> parse(String manifest) {
        String normalized = manifest.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        List<Node> nodes = new ArrayList<Node>();
        List<String> pending = new ArrayList<String>();
        boolean discontinuityBefore = false;
        for (String line : lines) {
            if (line.isEmpty() && pending.isEmpty()) {
                continue;
            }
            String trimmed = line.trim();
            if (trimmed.equals("#EXT-X-DISCONTINUITY")) {
                discontinuityBefore = true;
            }
            if (trimmed.startsWith("#EXTINF:")) {
                flushPending(nodes, pending);
                pending.add(line);
                continue;
            }
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                if (hasExtInf(pending)) {
                    nodes.add(new Segment(new ArrayList<String>(pending), line,
                            duration(pending), discontinuityBefore));
                    pending.clear();
                    discontinuityBefore = false;
                } else {
                    flushPending(nodes, pending);
                    nodes.add(new Line(line));
                }
            } else {
                pending.add(line);
            }
        }
        flushPending(nodes, pending);
        return nodes;
    }

    private static double duration(List<String> lines) {
        for (String line : lines) {
            String value = line.trim();
            if (!value.startsWith("#EXTINF:")) {
                continue;
            }
            int comma = value.indexOf(',');
            String number = value.substring(8, comma < 0 ? value.length() : comma);
            return Double.parseDouble(number);
        }
        return 0;
    }

    private static boolean hasExtInf(List<String> lines) {
        for (String line : lines) {
            if (line.trim().startsWith("#EXTINF:")) {
                return true;
            }
        }
        return false;
    }

    private static void flushPending(List<Node> nodes, List<String> pending) {
        for (String line : pending) {
            nodes.add(new Line(line));
        }
        pending.clear();
    }

    private static Rule matchRule(String baseUrl, Segment segment, List<Rule> rules) {
        URI base = URI.create(baseUrl);
        URI resolved = base.resolve(segment.uri);
        String url = resolved.toString();
        String host = resolved.getHost() == null ? "" : resolved.getHost().toLowerCase(Locale.US);
        String baseHost = base.getHost() == null ? "" : base.getHost().toLowerCase(Locale.US);
        for (Rule rule : rules) {
            boolean scopedBySuffix = !rule.playlistHostSuffixes.isEmpty()
                    && matchesHost(baseHost, rule.playlistHostSuffixes);
            boolean scopedByPattern = !rule.playlistHostPatterns.isEmpty()
                    && matchesPattern(baseHost, rule.playlistHostPatterns);
            if ((!rule.playlistHostSuffixes.isEmpty() || !rule.playlistHostPatterns.isEmpty())
                    && !scopedBySuffix && !scopedByPattern) {
                continue;
            }
            int signals = 0;
            if (matchesHost(host, rule.hostSuffixes)) {
                signals++;
            }
            if (matchesPattern(url, rule.segmentUrlPatterns)) {
                signals++;
            }
            if (rule.hasDurationRange()
                    && segment.durationSec >= rule.minDuration
                    && segment.durationSec <= rule.maxDuration) {
                signals++;
            }
            if (rule.requireDiscontinuity && segment.discontinuityBefore) {
                signals++;
            }
            if (rule.requireCrossDomain && !host.isEmpty() && !baseHost.isEmpty()
                    && !host.equals(baseHost)) {
                signals++;
            }
            if (signals >= rule.minimumSignals) {
                return rule;
            }
        }
        return null;
    }

    private static boolean matchesHost(String host, List<String> suffixes) {
        for (String suffix : suffixes) {
            String value = suffix.toLowerCase(Locale.US);
            if (host.equals(value) || host.endsWith("." + value)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesPattern(String url, List<java.util.regex.Pattern> patterns) {
        for (java.util.regex.Pattern pattern : patterns) {
            if (pattern.matcher(url).find()) {
                return true;
            }
        }
        return false;
    }

    private static String render(List<Node> nodes, boolean trailingNewline,
                                 int mediaSequenceIncrement, int discontinuitySequenceIncrement) {
        StringBuilder output = new StringBuilder();
        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            if (node instanceof Segment) {
                Segment segment = (Segment) node;
                if (segment.removed) {
                    continue;
                }
            } else if (node instanceof Line) {
                Line line = (Line) node;
                if (isSegmentPrefix(line.value)
                        && prefixesRemovedSegment(nodes, i)) {
                    continue;
                }
            }
            for (String line : node.lines()) {
                output.append(rewriteSequence(line, mediaSequenceIncrement,
                        discontinuitySequenceIncrement)).append('\n');
            }
        }
        if (!trailingNewline && output.length() > 0) {
            output.setLength(output.length() - 1);
        }
        return output.toString();
    }

    private static String rewriteSequence(String line, int mediaIncrement,
                                          int discontinuityIncrement) {
        if (mediaIncrement > 0 && line.trim().startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
            return incrementTag(line, "#EXT-X-MEDIA-SEQUENCE:", mediaIncrement);
        }
        if (discontinuityIncrement > 0
                && line.trim().startsWith("#EXT-X-DISCONTINUITY-SEQUENCE:")) {
            return incrementTag(line, "#EXT-X-DISCONTINUITY-SEQUENCE:", discontinuityIncrement);
        }
        return line;
    }

    private static String incrementTag(String line, String tag, int increment) {
        String trimmed = line.trim();
        BigInteger value = new BigInteger(trimmed.substring(tag.length()).trim());
        if (value.signum() < 0 || value.bitLength() > 64) {
            throw new IllegalArgumentException("Invalid HLS sequence");
        }
        BigInteger updated = value.add(BigInteger.valueOf(increment));
        if (updated.bitLength() > 64) {
            throw new IllegalArgumentException("HLS sequence overflow");
        }
        return tag + updated;
    }

    private static boolean isSegmentPrefix(String line) {
        String value = line.trim();
        return value.equals("#EXT-X-DISCONTINUITY")
                || value.startsWith("#EXT-X-PROGRAM-DATE-TIME:");
    }

    private static boolean prefixesRemovedSegment(List<Node> nodes, int index) {
        for (int i = index + 1; i < nodes.size(); i++) {
            Node next = nodes.get(i);
            if (next instanceof Segment) {
                Segment segment = (Segment) next;
                return segment.removed;
            }
            if (!(next instanceof Line)) {
                return false;
            }
            Line line = (Line) next;
            String value = line.value.trim();
            if (!isSegmentPrefix(value) && !isTransparentStateTag(value)) {
                return false;
            }
        }
        return false;
    }

    private static boolean isTransparentStateTag(String line) {
        String value = line.trim();
        return value.startsWith("#EXT-X-KEY:") || value.startsWith("#EXT-X-MAP:");
    }

    /* ---------------- 节点模型 ---------------- */

    private interface Node {
        List<String> lines();
    }

    private static final class Line implements Node {
        private final String value;

        Line(String value) {
            this.value = value;
        }

        @Override
        public List<String> lines() {
            return Arrays.asList(value);
        }
    }

    private static final class Segment implements Node {
        private final List<String> leadingLines;
        private final String uri;
        private final double durationSec;
        private final boolean discontinuityBefore;
        private boolean removed;
        String matchedRuleId;  // 匹配到的规则 ID，用于统计

        Segment(List<String> leadingLines, String uri, double durationSec,
                boolean discontinuityBefore) {
            this.leadingLines = leadingLines;
            this.uri = uri;
            this.durationSec = durationSec;
            this.discontinuityBefore = discontinuityBefore;
        }

        @Override
        public List<String> lines() {
            List<String> lines = new ArrayList<String>(leadingLines);
            lines.add(uri);
            return lines;
        }
    }

    /* ---------------- 结果和规则 ---------------- */

    public static class RemovedSegment {
        public final String adDomain;
        public final String ruleId;
        public final double startSeconds;
        public final double durationSec;

        public RemovedSegment(String adDomain, String ruleId,
                              double startSeconds, double durationSec) {
            this.adDomain = adDomain;
            this.ruleId = ruleId;
            this.startSeconds = startSeconds;
            this.durationSec = durationSec;
        }
    }

    public static class Result {
        public final String manifest;
        public final boolean changed;
        public final boolean fallback;
        public final int removedSegments;
        public final double removedDurationSec;
        public final Map<String, Long> ruleCounts;
        public final List<RemovedSegment> removedSegmentDetails;

        private Result(String manifest, boolean changed, boolean fallback,
                       int removedSegments, double removedDurationSec,
                       Map<String, Long> ruleCounts,
                       List<RemovedSegment> removedSegmentDetails) {
            this.manifest = manifest;
            this.changed = changed;
            this.fallback = fallback;
            this.removedSegments = removedSegments;
            this.removedDurationSec = removedDurationSec;
            this.ruleCounts = ruleCounts;
            this.removedSegmentDetails = removedSegmentDetails;
        }

        public static Result unchanged(String manifest) {
            return new Result(manifest, false, false, 0, 0,
                    Collections.<String, Long>emptyMap(),
                    Collections.<RemovedSegment>emptyList());
        }

        public static Result fallback(String manifest) {
            return new Result(manifest, false, true, 0, 0,
                    Collections.<String, Long>emptyMap(),
                    Collections.<RemovedSegment>emptyList());
        }
    }

    public static class Rule {
        private final String id;
        private final List<String> hostSuffixes;
        private final List<String> playlistHostSuffixes;
        private final List<java.util.regex.Pattern> playlistHostPatterns;
        private final List<java.util.regex.Pattern> segmentUrlPatterns;
        private final int minimumSignals;
        private final double minDuration;
        private final double maxDuration;
        private final boolean requireDiscontinuity;
        private final boolean requireCrossDomain;

        private Rule(Builder builder) {
            this.id = builder.id;
            this.hostSuffixes = Collections.unmodifiableList(
                    new ArrayList<String>(builder.hostSuffixes));
            this.playlistHostSuffixes = Collections.unmodifiableList(
                    new ArrayList<String>(builder.playlistHostSuffixes));
            this.playlistHostPatterns = compilePatterns(builder.playlistHostPatterns);
            this.segmentUrlPatterns = compilePatterns(builder.segmentUrlPatterns);
            this.minimumSignals = Math.max(1, builder.minimumSignals);
            this.minDuration = builder.minDuration;
            this.maxDuration = builder.maxDuration;
            this.requireDiscontinuity = builder.requireDiscontinuity;
            this.requireCrossDomain = builder.requireCrossDomain;
        }

        public boolean hasDurationRange() {
            return !Double.isNaN(minDuration) && !Double.isNaN(maxDuration);
        }

        private static boolean looksDangerous(String value) {
            return value.contains(".*.*") || value.contains(".+.+")
                    || value.matches(".*\\([^)]*[+*][^)]*\\)[+*].*");
        }

        private static List<java.util.regex.Pattern> compilePatterns(List<String> values) {
            if (values.size() > MAX_REGEX_COUNT) {
                throw new IllegalArgumentException("Too many HLS regex patterns");
            }
            List<java.util.regex.Pattern> patterns = new ArrayList<java.util.regex.Pattern>();
            for (String value : values) {
                if (value == null || value.length() > MAX_REGEX_LENGTH || looksDangerous(value)) {
                    throw new IllegalArgumentException("Unsafe HLS regex pattern");
                }
                patterns.add(java.util.regex.Pattern.compile(value));
            }
            return Collections.unmodifiableList(patterns);
        }

        public static Builder builder() {
            return new Builder();
        }

        public static class Builder {
            private String id = "unnamed";
            private List<String> hostSuffixes = Collections.emptyList();
            private List<String> playlistHostSuffixes = Collections.emptyList();
            private List<String> playlistHostPatterns = Collections.emptyList();
            private List<String> segmentUrlPatterns = Collections.emptyList();
            private int minimumSignals = 1;
            private double minDuration = Double.NaN;
            private double maxDuration = Double.NaN;
            private boolean requireDiscontinuity;
            private boolean requireCrossDomain;

            public Builder id(String value) {
                id = (value == null || value.isBlank()) ? "unnamed" : value;
                return this;
            }

            public Builder hostSuffixes(List<String> values) {
                hostSuffixes = values == null ? Collections.<String>emptyList() : values;
                return this;
            }

            public Builder playlistHostSuffixes(List<String> values) {
                playlistHostSuffixes = values == null ? Collections.<String>emptyList() : values;
                return this;
            }

            public Builder playlistHostPatterns(List<String> values) {
                playlistHostPatterns = values == null ? Collections.<String>emptyList() : values;
                return this;
            }

            public Builder segmentUrlPatterns(List<String> values) {
                segmentUrlPatterns = values == null ? Collections.<String>emptyList() : values;
                return this;
            }

            public Builder durationRange(double min, double max) {
                minDuration = min;
                maxDuration = max;
                return this;
            }

            public Builder requireDiscontinuity(boolean value) {
                requireDiscontinuity = value;
                return this;
            }

            public Builder requireCrossDomain(boolean value) {
                requireCrossDomain = value;
                return this;
            }

            public Builder minimumSignals(int value) {
                minimumSignals = value;
                return this;
            }

            public Rule build() {
                return new Rule(this);
            }
        }
    }
}
