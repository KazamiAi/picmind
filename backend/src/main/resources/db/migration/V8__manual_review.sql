ALTER TABLE sys_user ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'USER';

ALTER TABLE image_info ADD COLUMN ai_review_status INT NULL;
ALTER TABLE image_info ADD COLUMN ai_review_reason VARCHAR(1000) NOT NULL DEFAULT '';
ALTER TABLE image_info ADD COLUMN ai_review_feedback TEXT NULL;
ALTER TABLE image_info ADD COLUMN manual_review_decision VARCHAR(12) NOT NULL DEFAULT '';
ALTER TABLE image_info ADD COLUMN manual_review_reason VARCHAR(1000) NOT NULL DEFAULT '';
ALTER TABLE image_info ADD COLUMN manual_review_time DATETIME(6) NULL;

UPDATE image_info SET ai_review_status = status, ai_review_reason = failure_reason,
    ai_review_feedback = review_feedback
WHERE publish_requested = TRUE AND status IN (1, 2, 3, 4);

CREATE TABLE image_review_audit (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    image_id BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    decision VARCHAR(12) NOT NULL,
    content_rating VARCHAR(20) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    previous_status INT NOT NULL,
    ai_status INT NULL,
    ai_provider VARCHAR(40) NOT NULL DEFAULT '',
    ai_reason VARCHAR(1000) NOT NULL DEFAULT '',
    ai_feedback TEXT NULL,
    analysis_token VARCHAR(64) NOT NULL,
    image_version INT NOT NULL,
    create_time DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);
CREATE INDEX idx_review_audit_image ON image_review_audit (image_id, id);
CREATE INDEX idx_review_audit_reviewer ON image_review_audit (reviewer_id, create_time);
