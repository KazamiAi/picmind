CREATE TABLE sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(100) NOT NULL,
    password VARCHAR(100) NOT NULL,
    nickname VARCHAR(40) NOT NULL,
    avatar VARCHAR(500) DEFAULT '',
    create_time DATETIME(6) NOT NULL,
    update_time DATETIME(6) NOT NULL,
    CONSTRAINT uk_user_email UNIQUE (email)
);

CREATE TABLE image_info (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    title VARCHAR(80) NOT NULL,
    url VARCHAR(255) NOT NULL,
    storage_key VARCHAR(80) NOT NULL,
    content_type VARCHAR(30) NOT NULL,
    width INT NOT NULL,
    height INT NOT NULL,
    ai_tags TEXT NOT NULL,
    ai_description TEXT NOT NULL,
    status TINYINT NOT NULL DEFAULT 0,
    analysis_token VARCHAR(36) NOT NULL,
    failure_reason VARCHAR(255) NOT NULL DEFAULT '',
    like_count INT NOT NULL DEFAULT 0,
    comment_count INT NOT NULL DEFAULT 0,
    version INT NOT NULL DEFAULT 0,
    deleted TINYINT NOT NULL DEFAULT 0,
    create_time DATETIME(6) NOT NULL,
    update_time DATETIME(6) NOT NULL,
    CONSTRAINT fk_image_user FOREIGN KEY (user_id) REFERENCES sys_user(id),
    CONSTRAINT ck_image_status CHECK (status IN (0, 1, 2, 3))
);
CREATE INDEX idx_image_gallery ON image_info(deleted, status, create_time, id);
CREATE INDEX idx_image_owner ON image_info(user_id, deleted, create_time, id);
CREATE INDEX idx_image_recovery ON image_info(status, deleted, update_time);

CREATE TABLE image_comment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    image_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    content VARCHAR(500) NOT NULL,
    create_time DATETIME(6) NOT NULL,
    update_time DATETIME(6) NOT NULL,
    CONSTRAINT fk_comment_image FOREIGN KEY (image_id) REFERENCES image_info(id),
    CONSTRAINT fk_comment_user FOREIGN KEY (user_id) REFERENCES sys_user(id)
);
CREATE INDEX idx_comment_image ON image_comment(image_id, id);

CREATE TABLE image_like (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    image_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    create_time DATETIME(6) NOT NULL,
    update_time DATETIME(6) NOT NULL,
    CONSTRAINT uk_like_image_user UNIQUE (image_id, user_id),
    CONSTRAINT fk_like_image FOREIGN KEY (image_id) REFERENCES image_info(id),
    CONSTRAINT fk_like_user FOREIGN KEY (user_id) REFERENCES sys_user(id)
);
