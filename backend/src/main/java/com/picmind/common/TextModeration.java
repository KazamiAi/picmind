package com.picmind.common;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Component
public class TextModeration {
    private final List<String> words;

    public TextModeration() throws IOException {
        try (var stream = new ClassPathResource("moderation-words.txt").getInputStream()) {
            words = new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .map(TextModeration::normalize).toList();
        }
    }

    public boolean blocked(String content) {
        String value = normalize(content);
        return words.stream().anyMatch(value::contains);
    }

    public void validate(String content) {
        if (blocked(content)) {
            throw BusinessException.badRequest("内容包含不允许发布的词语，请修改后重试");
        }
    }

    public void validate(String content, String field) {
        String value = normalize(content);
        String matched = words.stream().filter(value::contains).limit(3).collect(Collectors.joining("、"));
        if (!matched.isEmpty()) {
            throw BusinessException.badRequest(field + "触发文字审核，涉及表述「" + matched
                    + "」。请检查并移除不适合公开的内容后重新提交。");
        }
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }
}
