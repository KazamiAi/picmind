package com.picmind.interaction;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.picmind.common.BusinessException;
import com.picmind.common.TextModeration;
import com.picmind.entity.ImageComment;
import com.picmind.entity.ImageInfo;
import com.picmind.entity.ImageLike;
import com.picmind.entity.User;
import com.picmind.event.ImageChanged;
import com.picmind.image.ImageStatus;
import com.picmind.image.ContentRating;
import com.picmind.mapper.CommentMapper;
import com.picmind.mapper.ImageMapper;
import com.picmind.mapper.LikeMapper;
import com.picmind.mapper.UserMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class InteractionService {
    private final ImageMapper images;
    private final LikeMapper likes;
    private final CommentMapper comments;
    private final UserMapper users;
    private final ApplicationEventPublisher events;
    private final TextModeration moderation;

    public InteractionService(ImageMapper images, LikeMapper likes, CommentMapper comments, UserMapper users,
                              ApplicationEventPublisher events, TextModeration moderation) {
        this.images = images;
        this.likes = likes;
        this.comments = comments;
        this.users = users;
        this.events = events;
        this.moderation = moderation;
    }

    @Transactional
    public InteractionDtos.LikeView setLike(long imageId, long userId, boolean liked) {
        ImageInfo image = requirePublished(images.lockById(imageId), userId);
        var query = Wrappers.<ImageLike>lambdaQuery().eq(ImageLike::getImageId, imageId).eq(ImageLike::getUserId, userId);
        boolean exists = likes.exists(query);
        if (liked != exists) {
            if (liked) {
                ImageLike like = new ImageLike();
                like.setImageId(imageId);
                like.setUserId(userId);
                likes.insert(like);
            } else {
                likes.delete(query);
            }
            image.setLikeCount(Math.max(0, image.getLikeCount() + (liked ? 1 : -1)));
            updateCounters(image);
            events.publishEvent(new ImageChanged("image.like", imageId, null));
        }
        return new InteractionDtos.LikeView(liked, image.getLikeCount());
    }

    @Transactional
    public InteractionDtos.CommentView comment(long imageId, long userId, String content) {
        moderation.validate(content);
        ImageInfo image = requirePublished(images.lockById(imageId), userId);
        ImageComment comment = new ImageComment();
        comment.setImageId(imageId);
        comment.setUserId(userId);
        comment.setContent(content.strip());
        comments.insert(comment);
        image.setCommentCount(image.getCommentCount() + 1);
        updateCounters(image);
        events.publishEvent(new ImageChanged("image.comment", imageId, null));
        return commentView(comment, users.selectById(userId));
    }

    public List<InteractionDtos.CommentView> comments(long imageId, long afterId) {
        return comments(imageId, afterId, 0);
    }

    public List<InteractionDtos.CommentView> comments(long imageId, long afterId, long userId) {
        requirePublished(images.selectById(imageId), userId);
        // Initial load shows the latest 50; subsequent cursor reads do not skip busy discussions.
        var query = Wrappers.<ImageComment>lambdaQuery().eq(ImageComment::getImageId, imageId);
        if (afterId > 0) {
            query.gt(ImageComment::getId, afterId).orderByAsc(ImageComment::getId);
        } else {
            query.orderByDesc(ImageComment::getId);
        }
        List<ImageComment> records = comments.selectList(query.last("LIMIT 50"));
        if (records.isEmpty()) {
            return List.of();
        }
        Map<Long, User> authors = new HashMap<>();
        users.selectByIds(records.stream().map(ImageComment::getUserId).distinct().toList())
                .forEach(user -> authors.put(user.getId(), user));
        return records.stream().sorted(java.util.Comparator.comparing(ImageComment::getId))
                .map(comment -> commentView(comment, authors.get(comment.getUserId()))).toList();
    }

    private InteractionDtos.CommentView commentView(ImageComment comment, User author) {
        return new InteractionDtos.CommentView(comment.getId(), comment.getImageId(), comment.getUserId(),
                author == null ? "用户" : author.getNickname(),
                author == null || author.getAvatar() == null ? "" : author.getAvatar(),
                comment.getContent(), comment.getCreateTime());
    }

    private void updateCounters(ImageInfo image) {
        // @Version adds a version predicate and increment; failure rolls back the like/comment insert as well.
        if (images.updateById(image) != 1) {
            throw new BusinessException(HttpStatus.CONFLICT, "图片已更新，请重试");
        }
    }

    private ImageInfo requirePublished(ImageInfo image, long userId) {
        User user = userId > 0 ? users.selectById(userId) : null;
        boolean showRestricted = user != null && Boolean.TRUE.equals(user.getShowRestricted());
        if (image == null || !Boolean.TRUE.equals(image.getPublishRequested()) || image.getStatus() != ImageStatus.COMPLETED
                || !ContentRating.canView(image.getContentRating(), showRestricted)) {
            throw BusinessException.notFound();
        }
        return image;
    }
}
