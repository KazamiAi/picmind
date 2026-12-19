ALTER TABLE image_info DROP CONSTRAINT ck_image_status;
ALTER TABLE image_info ADD CONSTRAINT ck_image_status CHECK (status IN (0, 1, 2, 3, 4));
ALTER TABLE image_info ADD COLUMN content_rating VARCHAR(20) NOT NULL DEFAULT 'GENERAL';
ALTER TABLE sys_user ADD COLUMN show_restricted BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_image_rating_visibility ON image_info (content_rating, publish_requested, status, deleted, create_time);
