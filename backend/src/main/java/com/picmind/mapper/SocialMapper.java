package com.picmind.mapper;

import com.picmind.social.SocialDtos;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

public interface SocialMapper {
    String FOLLOWING = "EXISTS (SELECT 1 FROM user_follow f WHERE f.follower_id = #{viewerId} AND f.following_id = u.id)";
    String FOLLOWS_YOU = "EXISTS (SELECT 1 FROM user_follow f WHERE f.follower_id = u.id AND f.following_id = #{viewerId})";
    String PROFILE = "u.id, u.nickname, u.avatar, u.create_time, "
            + "(SELECT COUNT(*) FROM user_follow f WHERE f.following_id = u.id) AS follower_count, "
            + "(SELECT COUNT(*) FROM user_follow f WHERE f.follower_id = u.id) AS following_count, "
            + FOLLOWING + " AS following, " + FOLLOWS_YOU + " AS follows_you, "
            + "(" + FOLLOWING + " AND " + FOLLOWS_YOU + ") AS friend ";
    String FILTER = "<where>"
            + "<if test=\"query != ''\">u.nickname LIKE #{query} ESCAPE '!'</if>"
            + "<if test=\"kind == 'following'\"> AND " + FOLLOWING + "</if>"
            + "<if test=\"kind == 'followers'\"> AND " + FOLLOWS_YOU + "</if>"
            + "<if test=\"kind == 'friends'\"> AND " + FOLLOWING + " AND " + FOLLOWS_YOU + "</if>"
            + "</where>";

    @Select("SELECT id FROM sys_user WHERE id = #{id} FOR UPDATE")
    Long lockUser(@Param("id") long id);

    @Select("SELECT " + PROFILE + "FROM sys_user u WHERE u.id = #{peerId}")
    SocialDtos.UserView profile(@Param("viewerId") long viewerId, @Param("peerId") long peerId);

    @Select("<script>SELECT " + PROFILE + " FROM sys_user u " + FILTER
            + " ORDER BY u.id DESC LIMIT #{size} OFFSET #{offset}</script>")
    List<SocialDtos.UserView> list(@Param("viewerId") long viewerId, @Param("kind") String kind,
                                  @Param("query") String query, @Param("offset") long offset,
                                  @Param("size") long size);

    @Select("<script>SELECT COUNT(*) FROM sys_user u " + FILTER + "</script>")
    long count(@Param("viewerId") long viewerId, @Param("kind") String kind, @Param("query") String query);

    @Select("SELECT " + PROFILE + ", m.id AS last_id, m.sender_id AS last_sender_id, "
            + "m.recipient_id AS last_recipient_id, m.content AS last_content, "
            + "m.create_time AS last_create_time, m.read_time AS last_read_time, "
            + "(SELECT COUNT(*) FROM private_message pm WHERE pm.sender_id = u.id "
            + "AND pm.recipient_id = #{viewerId} AND pm.read_time IS NULL) AS unread_count "
            + "FROM sys_user u LEFT JOIN private_message m ON m.id = (SELECT MAX(pm.id) FROM private_message pm "
            + "WHERE (pm.sender_id = #{viewerId} AND pm.recipient_id = u.id) "
            + "OR (pm.sender_id = u.id AND pm.recipient_id = #{viewerId})) "
            + "WHERE u.id <> #{viewerId} AND (m.id IS NOT NULL OR (" + FOLLOWING + " AND " + FOLLOWS_YOU + ")) "
            + "ORDER BY COALESCE(m.id, 0) DESC, u.id DESC LIMIT 100")
    List<SocialDtos.ConversationRow> conversations(@Param("viewerId") long viewerId);
}
