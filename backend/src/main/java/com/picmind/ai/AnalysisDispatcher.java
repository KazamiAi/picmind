package com.picmind.ai;

import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class AnalysisDispatcher {
    private final AnalysisWorker worker;
    private final AnalysisResultService results;

    public AnalysisDispatcher(AnalysisWorker worker, AnalysisResultService results) {
        this.worker = worker;
        this.results = results;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void dispatch(AnalysisRequested request) {
        try {
            worker.process(request);
        } catch (TaskRejectedException e) {
            results.fail(request.imageId(), request.token());
        }
    }
}
