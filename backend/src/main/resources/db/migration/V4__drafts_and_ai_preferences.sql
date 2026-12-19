ALTER TABLE image_info ADD COLUMN publish_requested BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE image_info ADD COLUMN generate_ai_description BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE image_info ADD COLUMN ai_guidance VARCHAR(300) NOT NULL DEFAULT '';
CREATE INDEX idx_image_public_gallery ON image_info(deleted, publish_requested, status, create_time, id);
CREATE INDEX idx_image_owner_collection ON image_info(user_id, deleted, publish_requested, create_time, id);
