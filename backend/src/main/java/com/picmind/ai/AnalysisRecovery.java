package com.picmind.ai;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.picmind.entity.ImageInfo;
import com.picmind.image.ImageStatus;
import com.picmind.mapper.ImageMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class AnalysisRecovery {
    private final ImageMapper images;
    private final AnalysisResultService results;

    public AnalysisRecovery(ImageMapper images, AnalysisResultService results) {
        this.images = images;
        this.results = results;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    public void recoverStale() {
        // Covers process restarts and transient DB failures after an AI request. Owners can retry safely.
        images.selectList(Wrappers.<ImageInfo>lambdaQuery().eq(ImageInfo::getStatus, ImageStatus.PROCESSING)
                .eq(ImageInfo::getPublishRequested, true)
                .lt(ImageInfo::getUpdateTime, LocalDateTime.now().minusMinutes(10)).last("LIMIT 100"))
                .forEach(image -> results.fail(image.getId(), image.getAnalysisToken()));
    }
}
