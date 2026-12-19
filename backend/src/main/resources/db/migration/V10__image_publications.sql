ALTER TABLE image_info ADD COLUMN publication_id VARCHAR(36) NULL;
ALTER TABLE image_info ADD COLUMN publication_position INT NOT NULL DEFAULT 0;
CREATE INDEX idx_image_publication ON image_info (publication_id, deleted, publication_position);
