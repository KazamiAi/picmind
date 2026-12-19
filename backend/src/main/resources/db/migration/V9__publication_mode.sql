ALTER TABLE image_info ADD COLUMN restricted_submission BOOLEAN NOT NULL DEFAULT FALSE;

-- Private previews approved before publication modes existed must be generated again.
-- Preserve the previous file classification so invalidating a preview cannot reveal a restricted file.
UPDATE image_info SET ai_preview_adopted = FALSE, ai_tags = '[]', ai_description = '', ai_provider = '',
    ai_review_status = NULL, ai_review_reason = '', ai_review_feedback = ''
WHERE publish_requested = FALSE AND ai_preview_adopted = TRUE;
