package com.pilipala.marcomovie;

import java.util.Arrays;
import java.util.List;

public final class AdBlockRulesChecks {
    public static void main(String[] args) {
        List<String> rules = AdBlockRules.parse("ads.example.com\n*.track.test\n# comment\nBAD HOST");
        check(rules.size() == 2, "invalid/comment rules removed");
        check(AdBlockRules.blocks("https://ads.example.com/banner.js", rules), "exact host");
        check(AdBlockRules.blocks("https://sub.ads.example.com/x", rules), "suffix host");
        check(AdBlockRules.blocks("https://x.track.test/pixel", rules), "wildcard subdomain");
        check(!AdBlockRules.blocks("https://track.test/pixel", rules), "wildcard excludes apex");
        check(!AdBlockRules.blocks("https://notexample.com/", rules), "host boundary");
        check(!AdBlockRules.blocks("data:text/plain,hello", rules), "non-http URL");
        String safe = AdBlockRules.sanitize("HTTPS://ads.example.com/path\nads.example.com\n*.track.test");
        check(safe.equals("ads.example.com\n*.track.test"), "sanitize and deduplicate");
        check(AdBlockRules.parse("localhost\nfoo..bar\nfoo:80").isEmpty(), "reject invalid hosts");
        System.out.println("AdBlockRulesChecks OK");
    }

    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
    }
}
