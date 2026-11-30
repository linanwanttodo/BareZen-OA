package com.linan.kb.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.linan.kb.entity.KbDocument;

/**
 * 知识文档服务接口
 *
 * <p>版本快照、作者兜底、浏览量自增、删除双轨校验等业务规则下沉于此，Controller 仅委托。</p>
 */
public interface IKbDocumentService extends IService<KbDocument> {

    /**
     * 新增文档（首版即生成版本快照 v1，作者由服务端按当前登录用户填充）
     *
     * @param doc 文档实体（含标题/分类/内容）
     * @return 是否成功
     */
    boolean createDocument(KbDocument doc);

    /**
     * 更新文档（更新前先写当前内容版本快照，保证历史可回溯）
     *
     * @param doc 文档实体（含 id 与待更新字段）
     * @return 是否成功
     */
    boolean updateDocument(KbDocument doc);

    /**
     * 删除文档（作者本人 OR 持删除权限，双轨校验）
     *
     * @param id     文档 ID
     * @param userId 当前用户 ID
     * @return 是否成功
     */
    boolean deleteDocument(Long id, Long userId);

    /**
     * 浏览文档：返回文档；浏览量经去重缓冲累计，由定时任务批量回写
     *
     * @param id        文档 ID
     * @param viewerKey 浏览者标识（用户 ID 或 IP 摘要），用于按人按天去重
     * @return 文档
     */
    KbDocument viewDocument(Long id, String viewerKey);

    /**
     * 把缓冲中的浏览增量批量回写数据库（调度任务调用）
     */
    void flushViewCounts();
}