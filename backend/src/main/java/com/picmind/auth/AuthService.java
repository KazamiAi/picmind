package com.picmind.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.picmind.common.BusinessException;
import com.picmind.entity.User;
import com.picmind.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Service
public class AuthService {
    private final UserMapper users;
    private final PasswordEncoder passwords;
    private final VerificationService verification;

    public AuthService(UserMapper users, PasswordEncoder passwords, VerificationService verification) {
        this.users = users;
        this.passwords = passwords;
        this.verification = verification;
    }

    @Transactional
    public void register(AuthDtos.Register request) {
        String email = EmailAddress.require(request.email());
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw BusinessException.badRequest("密码的 UTF-8 字节数不能超过 72");
        }
        if (users.exists(Wrappers.<User>lambdaQuery().eq(User::getEmail, email))) {
            throw new BusinessException(HttpStatus.CONFLICT, "该邮箱已注册");
        }
        verification.consume(email, request.code());
        User user = new User();
        user.setEmail(email);
        user.setPassword(passwords.encode(request.password()));
        user.setNickname(request.nickname().strip());
        user.setAvatar("");
        users.insert(user);
    }

    public User login(AuthDtos.Login request) {
        String email = EmailAddress.require(request.email());
        User user = users.selectOne(Wrappers.<User>lambdaQuery().eq(User::getEmail, email));
        if (user == null || !passwords.matches(request.password(), user.getPassword())) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "邮箱或密码错误");
        }
        return user;
    }

    public User requireUser(long userId) {
        User user = users.selectById(userId);
        if (user == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "请重新登录");
        }
        return user;
    }
}
