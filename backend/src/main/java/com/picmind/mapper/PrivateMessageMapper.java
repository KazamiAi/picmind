package com.picmind.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.picmind.entity.PrivateMessage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;

public interface PrivateMessageMapper extends BaseMapper<PrivateMessage> {
    String PAIR = "((sender_id = #{userId} AND recipient_id = #{peerId}) "
            + "OR (sender_id = #{peerId} AND recipient_id = #{userId}))";

    @Select("SELECT * FROM private_message WHERE " + PAIR + " ORDER BY id DESC LIMIT 50")
    List<PrivateMessage> recent(@Param("userId") long userId, @Param("peerId") long peerId);

    @Select("SELECT * FROM private_message WHERE " + PAIR + " AND id > #{afterId} ORDER BY id LIMIT 50")
    List<PrivateMessage> after(@Param("userId") long userId, @Param("peerId") long peerId,
                               @Param("afterId") long afterId);

    @Select("SELECT COUNT(*) FROM private_message WHERE " + PAIR)
    long historyCount(@Param("userId") long userId, @Param("peerId") long peerId);

    @Select("SELECT COUNT(*) FROM private_message WHERE recipient_id = #{userId} AND read_time IS NULL")
    long unreadCount(@Param("userId") long userId);

    @Update("UPDATE private_message SET read_time = CURRENT_TIMESTAMP, update_time = CURRENT_TIMESTAMP "
            + "WHERE recipient_id = #{userId} AND sender_id = #{peerId} AND id <= #{throughId} AND read_time IS NULL")
    int markRead(@Param("userId") long userId, @Param("peerId") long peerId, @Param("throughId") long throughId);
}
