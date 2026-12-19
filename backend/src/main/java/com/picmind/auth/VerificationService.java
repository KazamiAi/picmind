package com.picmind.auth;

import com.picmind.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;

@Service
public class VerificationService {
    private static final DefaultRedisScript<Long> CONSUME = new DefaultRedisScript<>("""
            local code = redis.call('GET', KEYS[1])
            if not code then return 0 end
            if code == ARGV[1] then
                redis.call('DEL', KEYS[1], KEYS[2])
                return 1
            end
            local attempts = redis.call('INCR', KEYS[2])
            if attempts == 1 then redis.call('EXPIRE', KEYS[2], 300) end
            if attempts >= 5 then redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private final StringRedisTemplate redis;
    private final JavaMailSender mail;
    private final RateLimiter limiter;
    private final String from;
    private final SecureRandom random = new SecureRandom();

    public VerificationService(StringRedisTemplate redis, JavaMailSender mail, RateLimiter limiter,
                               @Value("${picmind.mail-from}") String from) {
        this.redis = redis;
        this.mail = mail;
        this.limiter = limiter;
        this.from = from;
    }

    public void send(String email, String ip) {
        email = EmailAddress.require(email);
        limiter.check("mail:ip:" + ip, 10, 3600);
        limiter.check("mail:email:" + email, 1, 60);
        String code = "%06d".formatted(random.nextInt(1_000_000));
        redis.opsForValue().set("code:" + email, code, Duration.ofMinutes(5));
        redis.delete("code-attempts:" + email);
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("PicMind 注册验证码");
        message.setText("你的 PicMind 注册验证码是：" + code + "，5 分钟内有效。请勿向他人透露验证码。");
        try {
            mail.send(message);
        } catch (MailException e) {
            redis.delete("code:" + email);
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "邮件发送失败，请检查邮箱服务配置后重试");
        }
    }

    public void consume(String email, String code) {
        email = EmailAddress.require(email);
        Long result = redis.execute(CONSUME, List.of("code:" + email, "code-attempts:" + email), code);
        if (!Long.valueOf(1L).equals(result)) {
            throw BusinessException.badRequest("验证码错误或已过期，连续错误 5 次需重新获取");
        }
    }
}
