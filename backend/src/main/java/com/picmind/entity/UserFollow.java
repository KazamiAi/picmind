package com.picmind.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("user_follow")
public class UserFollow extends BaseEntity {
    private Long followerId;
    private Long followingId;

    public Long getFollowerId() { return followerId; }
    public void setFollowerId(Long followerId) { this.followerId = followerId; }
    public Long getFollowingId() { return followingId; }
    public void setFollowingId(Long followingId) { this.followingId = followingId; }
}
