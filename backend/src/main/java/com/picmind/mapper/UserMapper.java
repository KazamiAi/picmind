package com.picmind.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.picmind.entity.User;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface UserMapper extends BaseMapper<User> {
    @Select("SELECT * FROM sys_user WHERE id = #{id} FOR UPDATE")
    User lockById(@Param("id") long id);
}
