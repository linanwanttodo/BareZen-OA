package com.linan.kb.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.linan.kb.entity.KbDocumentVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 知识文档版本 Mapper
 *
 * @author BareZen Team
 */
@Mapper
public interface KbDocumentVersionMapper extends BaseMapper<KbDocumentVersion> {

    /**
     * 锁定读当前文档最大版本号（FOR UPDATE 穿透可重复读快照），须在事务内调用
     */
    @Select("SELECT MAX(version_no) FROM kb_document_version WHERE doc_id = #{docId} AND del_flag = 0 FOR UPDATE")
    Integer selectMaxVersionNoForUpdate(@Param("docId") Long docId);
}