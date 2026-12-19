package com.picmind.entity;

import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_user")
public class User extends BaseEntity {
    private String email;
    private String password;
    private String nickname;
    private String avatar;
    private String bio;
    private String avatarKey;
    private Integer avatarSize;
    private Boolean showRestricted = false;
    private String role = "USER";

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getAvatar() { return avatar; }
    public void setAvatar(String avatar) { this.avatar = avatar; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public String getAvatarKey() { return avatarKey; }
    public void setAvatarKey(String avatarKey) { this.avatarKey = avatarKey; }
    public Integer getAvatarSize() { return avatarSize; }
    public void setAvatarSize(Integer avatarSize) { this.avatarSize = avatarSize; }
    public Boolean getShowRestricted() { return showRestricted; }
    public void setShowRestricted(Boolean showRestricted) { this.showRestricted = showRestricted; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
}
