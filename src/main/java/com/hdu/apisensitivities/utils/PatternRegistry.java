package com.hdu.apisensitivities.utils;

import com.hdu.apisensitivities.entity.SensitiveType;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public class PatternRegistry {

    private static final Map<SensitiveType, Pattern> PATTERN_MAP = new HashMap<>();

    static {
        // 中国手机号
        PATTERN_MAP.put(SensitiveType.PHONE_NUMBER,
                Pattern.compile("(?:\\+86)?1[3-9]\\d{9}"));

        // 邮箱
        PATTERN_MAP.put(SensitiveType.EMAIL,
                Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"));

        // 身份证号（中国）
        PATTERN_MAP.put(SensitiveType.ID_CARD,
                Pattern.compile("\\b[1-9]\\d{5}(?:18|19|20)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])\\d{3}[0-9Xx]\\b"));

        // 银行卡号
        PATTERN_MAP.put(SensitiveType.BANK_CARD,
                Pattern.compile("\\b[1-9]\\d{12,18}\\b"));

        // API密钥（通用模式）
        PATTERN_MAP.put(SensitiveType.API_KEY,
                Pattern.compile("\\b(?:sk-|AKIA|apikey|secret[_-]?key)[A-Za-z0-9+/=]{10,100}\\b", Pattern.CASE_INSENSITIVE));

        // 信用卡号
        PATTERN_MAP.put(SensitiveType.CREDIT_CARD,
                Pattern.compile("\\b(?:4[0-9]{12}(?:[0-9]{3})?|5[1-5][0-9]{14}|3[47][0-9]{13}|3(?:0[0-5]|[68][0-9])[0-9]{11}|6(?:011|5[0-9]{2})[0-9]{12}|(?:2131|1800|35\\d{3})\\d{11})\\b"));

        // 护照号
        PATTERN_MAP.put(SensitiveType.PASSPORT,
                Pattern.compile("\\b[A-Z][0-9]{8}\\b|\\b[GgEe][0-9]{8}\\b"));
    }

    public static Pattern getPattern(SensitiveType type) {
        return PATTERN_MAP.get(type);
    }

    public static Map<SensitiveType, Pattern> getAllPatterns() {
        return new HashMap<>(PATTERN_MAP);
    }

    // 添加自定义模式
    public static void addCustomPattern(SensitiveType type, String regex) {
        PATTERN_MAP.put(type, Pattern.compile(regex));
    }
}
