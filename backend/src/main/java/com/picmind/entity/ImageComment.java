package com.picmind.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("image_comment")
public class ImageComment extends BaseEntity {
    private Long imageId;
    private Long userId;
    private String content;

    public Long getImageId() { return imageId; }
    public void setImageId(Long imageId) { this.imageId = imageId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
