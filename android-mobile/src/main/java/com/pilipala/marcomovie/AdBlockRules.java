package com.pilipala.marcomovie;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Small, conservative host-rule engine for WebView ad requests. */
final class AdBlockRules {
    static final int MAX_RULES = 256;
    static final int MAX_TEXT_LENGTH = 16_384;
    private static final Pattern HOST_LABEL = Pattern.compile("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");

    private AdBlockRules() {}

    static List<String> parse(String raw) {
        String safe = sanitize(raw);
        List<String> out = new ArrayList<>();
        if (safe.isEmpty()) return out;
        for (String line : safe.split("\\n")) out.add(line);
        return out;
    }

    /** Returns normalized host rules, one per line; invalid entries are omitted. */
    static String sanitize(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String input = raw.length() > MAX_TEXT_LENGTH ? raw.substring(0, MAX_TEXT_LENGTH) : raw;
        Set<String> rules = new LinkedHashSet<>();
        for (String line : input.split("[\\r\\n,;]+")) {
            String rule = normalizeRule(line);
            if (rule != null) {
                rules.add(rule);
                if (rules.size() >= MAX_RULES) break;
            }
        }
        StringBuilder out = new StringBuilder();
        for (String rule : rules) {
            if (out.length() > 0) out.append('\n');
            out.append(rule);
        }
        return out.toString();
    }

    static String normalizeRule(String raw) {
        if (raw == null) return null;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || value.startsWith("#")) return null;
        boolean wildcard = value.startsWith("*.");
        if (wildcard) value = value.substring(2);
        if (value.startsWith("http://") || value.startsWith("https://")) {
            try {
                URI uri = URI.create(value);
                if (uri.getUserInfo() != null || uri.getPort() != -1) return null;
                value = uri.getHost();
                if (value == null || value.isEmpty()) return null;
            } catch (Exception ignored) {
                return null;
            }
        }
        if (value.endsWith(".")) value = value.substring(0, value.length() - 1);
        if (value.length() > 253 || value.indexOf('/') >= 0 || value.indexOf(':') >= 0
                || value.indexOf('?') >= 0 || value.indexOf('#') >= 0 || value.indexOf('@') >= 0) return null;
        String[] labels = value.split("\\.", -1);
        if (labels.length < 2) return null;
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63 || !HOST_LABEL.matcher(label).matches()) return null;
        }
        return wildcard ? "*." + value : value;
    }

    static boolean blocks(String url, List<String> rules) {
        String host = extractHost(url);
        if (host.isEmpty() || rules == null || rules.isEmpty()) return false;
        for (String entry : rules) {
            String rule = normalizeRule(entry);
            if (rule == null) continue;
            if (rule.startsWith("*.")) {
                String suffix = rule.substring(2);
                if (host.endsWith("." + suffix)) return true;
            } else if (host.equals(rule) || host.endsWith("." + rule)) {
                return true;
            }
        }
        return false;
    }

    static String extractHost(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            String host = URI.create(url).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return "";
        }
    }
}
