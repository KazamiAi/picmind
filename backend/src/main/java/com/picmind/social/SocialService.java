package com.picmind.social;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.picmind.common.BusinessException;
import com.picmind.common.TextModeration;
import com.picmind.entity.PrivateMessage;
import com.picmind.entity.UserFollow;
import com.picmind.event.ImageChanged;
import com.picmind.mapper.FollowMapper;
import com.picmind.mapper.PrivateMessageMapper;
import com.picmind.mapper.SocialMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

@Service
public class SocialService {
    private final SocialMapper social;
    private final FollowMapper follows;
    private final PrivateMessageMapper messages;
    private final TextModeration moderation;
    private final ApplicationEventPublisher events;

    public SocialService(SocialMapper social, FollowMapper follows, PrivateMessageMapper messages,
                         TextModeration moderation, ApplicationEventPublisher events) {
        this.social = social;
        this.follows = follows;
        this.messages = messages;
        this.moderation = moderation;
        this.events = events;
    }

    public SocialDtos.PageView<SocialDtos.UserView> users(long userId, String kind, String query, long page, long size) {
        if (!Set.of("all", "following", "followers", "friends").contains(kind)
                || page < 1 || page > 10000 || size < 1 || size > 50 || query == null || query.length() > 100) {
            throw BusinessException.badRequest("用户列表查询参数不正确");
        }
        String search = query.strip();
        if (!search.isEmpty()) {
            search = "%" + search.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        }
        return new SocialDtos.PageView<>(social.list(userId, kind, search, (page - 1) * size, size),
                social.count(userId, kind, search), page, size);
    }

    public SocialDtos.UserView profile(long userId, long peerId) {
        SocialDtos.UserView profile = social.profile(userId, peerId);
        if (profile == null) throw BusinessException.notFound();
        return profile;
    }

    @Transactional
    public SocialDtos.UserView follow(long userId, long peerId, boolean enabled) {
        lockPair(userId, peerId);
        var pair = Wrappers.<UserFollow>lambdaQuery().eq(UserFollow::getFollowerId, userId)
                .eq(UserFollow::getFollowingId, peerId);
        boolean exists = follows.selectCount(pair) > 0;
        if (enabled && !exists) {
            UserFollow follow = new UserFollow();
            follow.setFollowerId(userId);
            follow.setFollowingId(peerId);
            follows.insert(follow);
        } else if (!enabled && exists) {
            follows.delete(pair);
        }
        if (enabled != exists) publishPair("social.follow", userId, peerId);
        return profile(userId, peerId);
    }

    public List<SocialDtos.ConversationView> conversations(long userId) {
        return social.conversations(userId).stream().map(SocialDtos.ConversationRow::view).toList();
    }

    public List<SocialDtos.MessageView> messages(long userId, long peerId, long afterId) {
        if (afterId < 0) throw BusinessException.badRequest("消息游标不能为负数");
        requireDifferent(userId, peerId);
        SocialDtos.UserView peer = profile(userId, peerId);
        if (!peer.friend() && messages.historyCount(userId, peerId) == 0) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "互相关注后可以开始私信");
        }
        var result = afterId == 0 ? messages.recent(userId, peerId) : messages.after(userId, peerId, afterId);
        return result.stream().sorted(Comparator.comparingLong(PrivateMessage::getId))
                .map(SocialDtos.MessageView::of).toList();
    }

    @Transactional
    public SocialDtos.MessageView send(long userId, long peerId, String content) {
        if (content == null || content.isBlank() || content.length() > 1000) {
            throw BusinessException.badRequest("私信不能为空且最多 1000 字");
        }
        String text = content.strip();
        moderation.validate(text);
        lockPair(userId, peerId);
        requireFriend(userId, peerId);
        PrivateMessage message = new PrivateMessage();
        message.setSenderId(userId);
        message.setRecipientId(peerId);
        message.setContent(text);
        messages.insert(message);
        publishPair("message.created", userId, peerId);
        return SocialDtos.MessageView.of(message);
    }

    @Transactional
    public SocialDtos.ReadView read(long userId, long peerId, long throughId) {
        if (throughId < 1) throw BusinessException.badRequest("已读消息游标必须为正数");
        lockPair(userId, peerId);
        requireFriend(userId, peerId);
        long changed = messages.markRead(userId, peerId, throughId);
        if (changed > 0) publishPair("message.read", userId, peerId);
        return new SocialDtos.ReadView(changed, messages.unreadCount(userId));
    }

    public SocialDtos.UnreadView unread(long userId) {
        return new SocialDtos.UnreadView(messages.unreadCount(userId));
    }

    private void requireFriend(long userId, long peerId) {
        if (!profile(userId, peerId).friend()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "仅互相关注的好友可以发送私信或标记已读");
        }
    }

    private void lockPair(long userId, long peerId) {
        requireDifferent(userId, peerId);
        // All follow, unfollow, send and read transactions lock both users in the same order.
        // A concurrent unfollow must finish before the friendship check, or wait until send commits.
        if (social.lockUser(Math.min(userId, peerId)) == null
                || social.lockUser(Math.max(userId, peerId)) == null) {
            throw BusinessException.notFound();
        }
    }

    private void requireDifferent(long userId, long peerId) {
        if (peerId < 1) throw BusinessException.notFound();
        if (userId == peerId) throw BusinessException.badRequest("不能关注自己或给自己发送私信");
    }

    private void publishPair(String type, long userId, long peerId) {
        // Identifiers only. EventHub dispatches AFTER_COMMIT, and never broadcasts these private events.
        events.publishEvent(new ImageChanged(type, peerId, userId));
        events.publishEvent(new ImageChanged(type, userId, peerId));
    }
}
