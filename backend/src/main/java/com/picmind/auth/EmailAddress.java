package com.picmind.auth;

import com.picmind.common.BusinessException;

import java.util.Locale;
import java.util.regex.Pattern;

/** Shared canonical address for mail limits, verification codes, and account lookups. */
public final class EmailAddress {
    public static final String REGEXP = "(?:[1-9][0-9]{4,11}@qq\\.com|[a-z0-9._%+\\-]{1,64}@gmail\\.com)";
    public static final String MESSAGE = "请输入有效的数字 QQ 邮箱或 Gmail 邮箱";
    private static final Pattern ALLOWED = Pattern.compile(REGEXP);

    private EmailAddress() { }

    public static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public static String require(String email) {
        String normalized = normalize(email);
        if (normalized == null || !ALLOWED.matcher(normalized).matches()) {
            throw BusinessException.badRequest(MESSAGE);
        }
        return normalized;
    }
}
