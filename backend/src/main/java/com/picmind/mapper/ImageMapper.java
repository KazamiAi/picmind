package com.picmind.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.picmind.entity.ImageInfo;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ImageMapper extends BaseMapper<ImageInfo> {
    // Both order clauses are fixed service constants, never request text. Filter before ranking and pagination.
    @Select("SELECT * FROM (SELECT image_info.*, ROW_NUMBER() OVER (PARTITION BY "
            + "COALESCE(publication_id, CONCAT('single:', id)) ORDER BY ${rankOrder}) AS publication_rank "
            + "FROM image_info ${ew.customSqlSegment}) grouped_images WHERE publication_rank = 1 ORDER BY ${resultOrder}")
    Page<ImageInfo> selectGroupedPage(Page<ImageInfo> page, @Param(Constants.WRAPPER) Wrapper<ImageInfo> conditions,
                                     @Param("rankOrder") String rankOrder, @Param("resultOrder") String resultOrder);

    // Serialize interactions and deletion per image; the unique like key remains the final invariant.
    @Select("SELECT * FROM image_info WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    ImageInfo lockById(@Param("id") long id);

    // Event delivery must retain the rating of logically deleted images.
    @Select("SELECT * FROM image_info WHERE id = #{id}")
    ImageInfo selectForEvent(@Param("id") long id);
}
