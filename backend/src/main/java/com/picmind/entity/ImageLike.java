package com.picmind.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("image_like")
public class ImageLike extends BaseEntity {
    private Long imageId;
    private Long userId;

    public Long getImageId() { return imageId; }
    public void setImageId(Long imageId) { this.imageId = imageId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
}
