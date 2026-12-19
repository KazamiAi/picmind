package com.picmind.auth;

import com.picmind.entity.User;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
    private AuthDtos() { }

    public record SendCode(@NotBlank @Pattern(regexp = EmailAddress.REGEXP, message = EmailAddress.MESSAGE) String email) {
        public SendCode { email = EmailAddress.normalize(email); }
    }

    public record Register(
            @NotBlank @Pattern(regexp = EmailAddress.REGEXP, message = EmailAddress.MESSAGE) String email,
            @NotBlank @Pattern(regexp = "[0-9]{6}", message = "验证码为 6 位数字") String code,
            @NotBlank @Size(min = 8, max = 64, message = "密码长度应为 8–64 个字符") String password,
            @NotBlank @Size(max = 40, message = "昵称最多 40 字") String nickname) {
        public Register { email = EmailAddress.normalize(email); }
    }

    public record Login(@NotBlank @Size(max = 100)
                        @Pattern(regexp = EmailAddress.REGEXP, message = EmailAddress.MESSAGE) String email,
                        @NotBlank @Size(max = 64) String password) {
        public Login { email = EmailAddress.normalize(email); }
    }

    public record UserView(long id, String email, String nickname, String avatar, boolean admin) {
        public UserView(long id, String email, String nickname, String avatar) {
            this(id, email, nickname, avatar, false);
        }
        public static UserView of(User user) {
            return new UserView(user.getId(), user.getEmail(), user.getNickname(), user.getAvatar(),
                    "ADMIN".equals(user.getRole()));
        }
    }
}
