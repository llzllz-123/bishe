package com.bishe.resume.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bishe.resume.entity.Job;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface JobMapper extends BaseMapper<Job> {

    @Update("UPDATE job SET view_count = COALESCE(view_count, 0) + 1 WHERE id = #{id}")
    int incrementViewCount(@Param("id") Long id);

    @Update("UPDATE job SET apply_count = COALESCE(apply_count, 0) + 1 WHERE id = #{id}")
    int incrementApplyCount(@Param("id") Long id);
}
