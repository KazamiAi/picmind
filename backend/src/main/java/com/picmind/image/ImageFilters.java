package com.picmind.image;

import com.picmind.common.BusinessException;

import java.util.Set;

/** Validated discovery filters; values never become SQL identifiers or SQL fragments. */
public record ImageFilters(String sort, String period, String orientation, String explanation, String rating) {
    public ImageFilters {
        require(Set.of("latest", "popular", "discussed"), sort, "排序方式");
        require(Set.of("all", "day", "week", "month"), period, "上传时间");
        require(Set.of("all", "landscape", "portrait", "square"), orientation, "图片方向");
        require(Set.of("all", "with", "without"), explanation, "AI 解释");
        require(Set.of("all", "general", "restricted"), rating, "内容分级");
    }

    public static ImageFilters defaults() {
        return new ImageFilters("latest", "all", "all", "all", "all");
    }

    private static void require(Set<String> allowed, String value, String label) {
        if (value == null || !allowed.contains(value)) throw BusinessException.badRequest("无效的" + label + "筛选");
    }
}
