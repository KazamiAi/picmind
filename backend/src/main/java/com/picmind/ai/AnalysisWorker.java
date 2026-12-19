package com.picmind.ai;

import com.picmind.entity.ImageInfo;
import com.picmind.image.ImageStatus;
import com.picmind.mapper.ImageMapper;
import com.picmind.storage.FileStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class AnalysisWorker {
    private static final Logger log = LoggerFactory.getLogger(AnalysisWorker.class);
    private final ImageMapper images;
    private final FileStorage storage;
    private final VisionClient vision;
    private final AnalysisResultService results;

    public AnalysisWorker(ImageMapper images, FileStorage storage, VisionClient vision, AnalysisResultService results) {
        this.images = images;
        this.storage = storage;
        this.vision = vision;
        this.results = results;
    }

    @Async("aiExecutor")
    public void process(AnalysisRequested request) {
        try {
            ImageInfo image = images.selectById(request.imageId());
            if (image == null || !Boolean.TRUE.equals(image.getPublishRequested()) || image.getStatus() != ImageStatus.PROCESSING
                    || !request.token().equals(image.getAnalysisToken())) {
                return;
            }
            results.complete(image.getId(), request.token(), vision.analyze(storage.path(image.getStorageKey()),
                    Boolean.TRUE.equals(image.getGenerateAiDescription()), image.getAiGuidance(),
                    Boolean.TRUE.equals(image.getRestrictedSubmission())));
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("AI image {} failed: {}", request.imageId(), e.getClass().getSimpleName());
            try {
                results.fail(request.imageId(), request.token());
            } catch (RuntimeException persistenceFailure) {
                log.error("AI result persistence failed for image {}; recovery will retry", request.imageId());
            }
        }
    }
}
