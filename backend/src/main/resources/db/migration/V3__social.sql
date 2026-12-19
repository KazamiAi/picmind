CREATE TABLE user_follow (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    follower_id BIGINT NOT NULL,
    following_id BIGINT NOT NULL,
    create_time DATETIME(6) NOT NULL,
    update_time DATETIME(6) NOT NULL,
    CONSTRAINT uk_follow_pair UNIQUE (follower_id, following_id),
    CONSTRAINT ck_follow_not_self CHECK (follower_id <> following_id),
    CONSTRAINT fk_follow_follower FOREIGN KEY (follower_id) REFERENCES sys_user(id),
    CONSTRAINT fk_follow_following FOREIGN KEY (following_id) REFERENCES sys_user(id)
);
CREATE INDEX idx_follow_target ON user_follow(following_id, follower_id);

CREATE TABLE private_message (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    sender_id BIGINT NOT NULL,
    recipient_id BIGINT NOT NULL,
    content VARCHAR(1000) NOT NULL,
    read_time DATETIME(6) DEFAULT NULL,
    create_time DATETIME(6) NOT NULL,
    update_time DATETIME(6) NOT NULL,
    CONSTRAINT ck_message_not_self CHECK (sender_id <> recipient_id),
    CONSTRAINT fk_message_sender FOREIGN KEY (sender_id) REFERENCES sys_user(id),
    CONSTRAINT fk_message_recipient FOREIGN KEY (recipient_id) REFERENCES sys_user(id)
);
CREATE INDEX idx_message_pair ON private_message(sender_id, recipient_id, id);
CREATE INDEX idx_message_unread ON private_message(recipient_id, read_time, sender_id, id);
