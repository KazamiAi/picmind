package com.picmind.ai;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Owner-only review observations. Unknown provider decisions must not become invented violations. */
public record ReviewFeedback(String source, boolean detailsAvailable, String summary, List<Issue> issues) {
    private static final Set<String> SOURCES = Set.of("ai", "provider", "local", "legacy", "manual");
    private static final Set<String> TARGETS = Set.of("image", "title", "description", "guidance", "generated");

    public ReviewFeedback {
        if (!SOURCES.contains(source)) {
            throw new IllegalArgumentException("Unknown review feedback source");
        }
        summary = bounded(summary, 1000);
        issues = issues == null ? List.of() : issues.stream().filter(Objects::nonNull).limit(8).toList();
        // A summary alone is preserved, but is not presented as a set of detailed observations.
        detailsAvailable = detailsAvailable && !issues.isEmpty();
    }

    public record Issue(String target, String category, String reason, String location, String suggestion) {
        public Issue {
            if (!validTarget(target)) {
                throw new IllegalArgumentException("Unknown review feedback target");
            }
            category = bounded(category, 40);
            reason = bounded(reason, 400);
            location = bounded(location, 120);
            suggestion = bounded(suggestion, 400);
        }
    }

    public static boolean validTarget(String target) {
        return target != null && TARGETS.contains(target);
    }

    public static String bounded(String value, int limit) {
        String text = value == null ? "" : value.strip();
        if (text.length() <= limit) {
            return text;
        }
        int end = limit;
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }

    public static ReviewFeedback legacy(String reason) {
        String existing = bounded(reason, 800);
        String summary = (existing.isBlank() ? "内容审核未通过。" : existing + "。")
                + "这条记录未保存逐项审核说明，无法确认具体命中位置。请检查内容是否适合公开，修改后重新提交以获取新的审核结果。";
        return new ReviewFeedback("legacy", false, summary, List.of());
    }

    public static ReviewFeedback providerOpaque() {
        return new ReviewFeedback("provider", false,
                "AI 服务拦截了本次请求，但供应商未返回具体命中类别或位置，无法确定是图片、解释关键词还是生成结果触发。"
                        + "请检查图片和解释关键词是否适合公开；如发现不合规内容，请移除后重新提交。", List.of());
    }

    public static ReviewFeedback generatedText() {
        String reason = "AI 生成的标签或解释触发了本站文字审核；这项结果针对生成文本，不能据此断定图片本身违规。";
        return new ReviewFeedback("local", true, reason,
                List.of(new Issue("generated", "文字审核", reason, "AI 生成的标签或解释",
                        "请检查图片与解释关键词是否存在不适合公开的内容，修改相关内容后重新提交；如认为审核有误，可联系管理员核查。")));
    }
}
