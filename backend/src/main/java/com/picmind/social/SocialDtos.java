package com.picmind.social;

import com.picmind.entity.PrivateMessage;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public final class SocialDtos {
    private SocialDtos() { }

    public record PageView<T>(List<T> records, long total, long page, long size) { }

    /** Public profiles deliberately contain no email, password or storage key. */
    public record UserView(long id, String nickname, String avatar, LocalDateTime createTime,
                           long followerCount, long followingCount, boolean following,
                           boolean followsYou, boolean friend) { }

    public record MessageInput(@NotBlank @Size(max = 1000, message = "私信最多 1000 字") String content) { }
    public record ReadInput(@Positive long throughId) { }
    public record ReadView(long updated, long unreadCount) { }
    public record UnreadView(long count) { }

    public record MessageView(long id, long senderId, long recipientId, String content,
                              LocalDateTime createTime, LocalDateTime readTime) {
        public static MessageView of(PrivateMessage message) {
            return new MessageView(message.getId(), message.getSenderId(), message.getRecipientId(),
                    message.getContent(), message.getCreateTime(), message.getReadTime());
        }
    }

    public record ConversationView(UserView peer, MessageView lastMessage, long unreadCount) { }

    /** Flat SQL projection used to fetch up to 100 conversations in one query. */
    public record ConversationRow(long id, String nickname, String avatar, LocalDateTime createTime,
                                  long followerCount, long followingCount, boolean following,
                                  boolean followsYou, boolean friend, Long lastId, Long lastSenderId,
                                  Long lastRecipientId, String lastContent, LocalDateTime lastCreateTime,
                                  LocalDateTime lastReadTime, long unreadCount) {
        public ConversationView view() {
            UserView peer = new UserView(id, nickname, avatar, createTime, followerCount, followingCount,
                    following, followsYou, friend);
            MessageView last = lastId == null ? null : new MessageView(lastId, lastSenderId,
                    lastRecipientId, lastContent, lastCreateTime, lastReadTime);
            return new ConversationView(peer, last, unreadCount);
        }
    }
}
