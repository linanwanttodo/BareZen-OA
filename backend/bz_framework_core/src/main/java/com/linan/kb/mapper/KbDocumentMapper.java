package com.linan.kb.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.linan.kb.entity.KbDocument;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 知识文档 Mapper
 *
 * @author BareZen Team
 */
@Mapper
public interface KbDocumentMapper extends BaseMapper<KbDocument> {

    /**
     * 按主键加行锁读取文档（SELECT ... FOR UPDATE），须在事务内调用
     */
    @Select("SELECT * FROM kb_document WHERE id = #{id} FOR UPDATE")
    KbDocument selectByIdForUpdate(@Param("id") Long id);
}
