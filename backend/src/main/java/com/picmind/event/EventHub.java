package com.picmind.event;

import com.picmind.auth.SessionService;
import com.picmind.common.BusinessException;
import com.picmind.entity.ImageInfo;
import com.picmind.entity.User;
import com.picmind.image.ContentRating;
import com.picmind.image.ImageStatus;
import com.picmind.mapper.ImageMapper;
import com.picmind.mapper.UserMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class EventHub {
    private record Connection(long userId, String token, SseEmitter emitter) { }
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final SessionService sessions;
    private final ImageMapper images;
    private final UserMapper users;

    public EventHub(SessionService sessions, ImageMapper images, UserMapper users) {
        this.sessions = sessions;
        this.images = images;
        this.users = users;
    }

    public synchronized SseEmitter open(long userId, String token) {
        if (connections.size() >= 1000 || connections.values().stream().filter(c -> c.userId() == userId).count() >= 5) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "实时连接过多，请关闭多余标签页后重试");
        }
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        String id = UUID.randomUUID().toString();
        Connection connection = new Connection(userId, token, emitter);
        connections.put(id, connection);
        emitter.onCompletion(() -> connections.remove(id));
        emitter.onTimeout(() -> close(id, connection));
        emitter.onError(error -> connections.remove(id));
        send(id, connection, "ready", Map.of("message", "connected"));
        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onChange(ImageChanged change) {
        ImageInfo image = null;
        if (change.recipient() == null && change.type().startsWith("image.")
                && !"image.visibility".equals(change.type())) {
            image = images.selectForEvent(change.imageId());
            if (image == null || !Boolean.TRUE.equals(image.getPublishRequested())
                    || image.getStatus() != ImageStatus.COMPLETED || !ContentRating.isKnown(image.getContentRating())) {
                return;
            }
        }
        ImageInfo publicImage = image;
        Map<Long, Boolean> preferences = new HashMap<>();
        Map<Long, Boolean> administrators = new HashMap<>();
        connections.forEach((id, connection) -> {
            if (change.recipient() == null || change.recipient() == connection.userId()) {
                if ("admin.review-queue".equals(change.type())
                        && !administrators.computeIfAbsent(connection.userId(), userId -> {
                            User user = users.selectById(userId);
                            return user != null && "ADMIN".equals(user.getRole());
                        })) return;
                if (publicImage != null && ContentRating.RESTRICTED.equals(publicImage.getContentRating())
                        && !preferences.computeIfAbsent(connection.userId(), userId -> {
                            User user = users.selectById(userId);
                            return user != null && Boolean.TRUE.equals(user.getShowRestricted());
                        })) {
                    return;
                }
                send(id, connection, change.type(), Map.of("imageId", change.imageId()));
            }
        });
        if ("image.analysis".equals(change.type()) && change.recipient() != null) {
            onChange(new ImageChanged("admin.review-queue", change.imageId(), null));
        }
    }

    @Scheduled(fixedDelay = 20_000)
    public void heartbeat() {
        connections.forEach((id, connection) -> send(id, connection, "heartbeat", Map.of("time", System.currentTimeMillis())));
    }

    private void send(String id, Connection connection, String type, Object data) {
        try {
            if (!Long.valueOf(connection.userId()).equals(sessions.resolveToken(connection.token()))) {
                close(id, connection);
                return;
            }
            synchronized (connection.emitter()) {
                connection.emitter().send(SseEmitter.event().name(type).reconnectTime(3000).data(data));
            }
        } catch (IOException | RuntimeException e) {
            close(id, connection);
        }
    }

    private void close(String id, Connection connection) {
        connections.remove(id, connection);
        connection.emitter().complete();
    }

    @PreDestroy
    public void shutdown() {
        connections.forEach(this::close);
    }
}
