package com.picmind.ai;

import java.util.List;

public record VisionResult(boolean safe, List<String> tags, String description, String reason, String provider,
                           ReviewFeedback reviewFeedback, String contentRating, boolean reviewRequired) {
    public VisionResult(boolean safe, List<String> tags, String description, String reason) {
        this(safe, tags, description, reason, "zhipu", null, "GENERAL", false);
    }

    public VisionResult(boolean safe, List<String> tags, String description, String reason, String provider) {
        this(safe, tags, description, reason, provider, null, "GENERAL", false);
    }

    public VisionResult(boolean safe, List<String> tags, String description, String reason, String provider,
                        ReviewFeedback reviewFeedback) {
        this(safe, tags, description, reason, provider, reviewFeedback, "GENERAL", false);
    }

    public VisionResult withProvider(String value) {
        return new VisionResult(safe, tags, description, reason, value, reviewFeedback, contentRating, reviewRequired);
    }
}
