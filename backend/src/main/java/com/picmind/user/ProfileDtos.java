package com.picmind.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public final class ProfileDtos {
    private ProfileDtos() { }
    public record UpdateProfile(@NotBlank @Size(max = 40) String nickname, @Size(max = 300) String bio) { }
    public record ContentPreferences(boolean showRestricted) { }
    public record UpdateContentPreferences(@NotNull Boolean showRestricted, Boolean adultConfirmed) { }
    public record ProfileView(long id, String nickname, String avatar, String bio, int avatarSize,
                              LocalDateTime createTime, long imageCount) { }
}
