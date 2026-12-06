package com.pilipala.marcomovie;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** 从 Assets 加载 HLS 去广告规则包（对应 MXbox AdEngineRuleLoader）。 */
public final class AdEngineRuleLoader {

    private static final String ASSET = "rules/hls_rules.json";
    private static volatile AdEngineRulePackage cached;

    private AdEngineRuleLoader() {}

    public static AdEngineRulePackage getPackage(Context ctx) {
        AdEngineRulePackage value = cached;
        if (value != null) return value;
        synchronized (AdEngineRuleLoader.class) {
            if (cached == null) {
                cached = load(ctx);
            }
            return cached;
        }
    }

    private static AdEngineRulePackage load(Context ctx) {
        try {
            InputStream is = ctx.getAssets().open(ASSET);
            String json = readFully(is);
            is.close();
            return AdEngineRulePackage.parse(json);
        } catch (Exception e) {
            return new AdEngineRulePackage();
        }
    }

    public static void clearCache() {
        cached = null;
    }

    private static String readFully(InputStream is) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        char[] buf = new char[8192];
        int n;
        while ((n = r.read(buf)) > 0) {
            sb.append(buf, 0, n);
        }
        return sb.toString();
    }
}
