package com.picmind.interaction;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public final class InteractionDtos {
    private InteractionDtos() { }

    public record CommentInput(@NotBlank @Size(max = 500, message = "评论最多 500 字") String content) { }
    public record CommentView(long id, long imageId, long userId, String nickname, String avatar,
                              String content, LocalDateTime createTime) {
        public CommentView(long id, long imageId, long userId, String nickname, String content, LocalDateTime createTime) {
            this(id, imageId, userId, nickname, "", content, createTime);
        }
    }
    public record LikeView(boolean liked, int likeCount) { }
}
