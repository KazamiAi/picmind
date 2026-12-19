package com.picmind.user;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.picmind.auth.AuthDtos;
import com.picmind.common.BusinessException;
import com.picmind.common.TextModeration;
import com.picmind.entity.ImageInfo;
import com.picmind.entity.User;
import com.picmind.event.ImageChanged;
import com.picmind.image.ImageStatus;
import com.picmind.image.ContentRating;
import com.picmind.mapper.ImageMapper;
import com.picmind.mapper.UserMapper;
import com.picmind.storage.FileStorage;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@Service
public class ProfileService {
    private final UserMapper users;
    private final ImageMapper images;
    private final FileStorage storage;
    private final TextModeration moderation;
    private final ApplicationEventPublisher events;

    public ProfileService(UserMapper users, ImageMapper images, FileStorage storage,
                          TextModeration moderation, ApplicationEventPublisher events) {
        this.users = users;
        this.images = images;
        this.storage = storage;
        this.moderation = moderation;
        this.events = events;
    }

    public ProfileDtos.ProfileView profile(long id, long viewerId) {
        User user = requireUser(id);
        boolean showRestricted = Boolean.TRUE.equals(requireUser(viewerId).getShowRestricted());
        var query = Wrappers.<ImageInfo>lambdaQuery().eq(ImageInfo::getUserId, id);
        if (showRestricted) query.in(ImageInfo::getContentRating, ContentRating.GENERAL, ContentRating.RESTRICTED);
        else query.eq(ImageInfo::getContentRating, ContentRating.GENERAL);
        if (id != viewerId) {
            query.eq(ImageInfo::getPublishRequested, true).eq(ImageInfo::getStatus, ImageStatus.COMPLETED);
        }
        return new ProfileDtos.ProfileView(id, user.getNickname(), user.getAvatar(),
                user.getBio() == null ? "" : user.getBio(), user.getAvatarSize() == null ? 0 : user.getAvatarSize(),
                user.getCreateTime(), images.selectCount(query));
    }

    public ProfileDtos.ContentPreferences contentPreferences(long userId) {
        return new ProfileDtos.ContentPreferences(Boolean.TRUE.equals(requireUser(userId).getShowRestricted()));
    }

    @Transactional
    public ProfileDtos.ContentPreferences updateContentPreferences(long userId, ProfileDtos.UpdateContentPreferences input) {
        User user = users.lockById(userId);
        if (user == null) throw BusinessException.notFound();
        if (input == null || input.showRestricted() == null) {
            throw BusinessException.badRequest("请选择是否展示限制级内容");
        }
        if (Boolean.TRUE.equals(input.showRestricted()) && !Boolean.TRUE.equals(input.adultConfirmed())) {
            throw BusinessException.badRequest("请先确认你已年满 18 周岁，再开启限制级内容展示");
        }
        user.setShowRestricted(input.showRestricted());
        users.updateById(user);
        events.publishEvent(new ImageChanged("content.preferences", userId, userId));
        return new ProfileDtos.ContentPreferences(Boolean.TRUE.equals(user.getShowRestricted()));
    }

    @Transactional
    public AuthDtos.UserView update(long userId, ProfileDtos.UpdateProfile input) {
        User user = users.lockById(userId);
        if (user == null) throw BusinessException.notFound();
        String nickname = input.nickname().strip();
        String bio = input.bio() == null ? "" : input.bio().strip();
        if (nickname.isBlank() || nickname.length() > 40 || bio.length() > 300) {
            throw BusinessException.badRequest("昵称需为 1–40 字，简介最多 300 字");
        }
        moderation.validate(nickname);
        moderation.validate(bio);
        user.setNickname(nickname);
        user.setBio(bio);
        users.updateById(user);
        events.publishEvent(new ImageChanged("user.updated", userId, null));
        return AuthDtos.UserView.of(user);
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthDtos.UserView avatar(long userId, MultipartFile file, int x, int y, int cropSize, int outputSize) throws IOException {
        User user = users.lockById(userId);
        if (user == null) throw BusinessException.notFound();
        FileStorage.StoredFile avatar = storage.storeAvatar(file, x, y, cropSize, outputSize);
        String previous = user.getAvatarKey();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) storage.delete(avatar.key());
                else if (previous != null && !previous.isBlank()) storage.delete(previous);
            }
        });
        user.setAvatarKey(avatar.key());
        user.setAvatarSize(outputSize);
        user.setAvatar("/api/users/" + userId + "/avatar?v=" + UUID.randomUUID());
        users.updateById(user);
        events.publishEvent(new ImageChanged("user.updated", userId, null));
        return AuthDtos.UserView.of(user);
    }

    public User requireUser(long userId) {
        User user = users.selectById(userId);
        if (user == null) throw BusinessException.notFound();
        return user;
    }
}
