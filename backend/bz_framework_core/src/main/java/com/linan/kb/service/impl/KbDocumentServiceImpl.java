package com.linan.kb.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.linan.core.common.exception.BusinessException;
import com.linan.core.kb.ViewCountBuffer;
import com.linan.core.security.PermissionService;
import com.linan.core.security.interceptor.AuthInterceptor;
import com.linan.kb.entity.KbDocument;
import com.linan.kb.entity.KbDocumentVersion;
import com.linan.kb.mapper.KbDocumentMapper;
import com.linan.kb.mapper.KbDocumentVersionMapper;
import com.linan.kb.service.IKbDocumentService;
import com.linan.kb.service.IKbDocumentVersionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 知识文档服务实现
 *
 * <p>集中承载版本快照、作者兜底、浏览量自增、删除双轨校验等业务规则，
 * 使 Controller 退化为参数绑定与 Result 委托。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbDocumentServiceImpl extends ServiceImpl<KbDocumentMapper, KbDocument>
        implements IKbDocumentService {

    private final IKbDocumentVersionService versionService;
    private final KbDocumentVersionMapper versionMapper;
    private final PermissionService permissionService;
    private final ViewCountBuffer viewCountBuffer;

    /** 文档状态：草稿（新建文档的默认状态，1=已发布） */
    private static final String STATUS_DRAFT = "0";

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean createDocument(KbDocument doc) {
        if (doc.getStatus() == null || doc.getStatus().isEmpty()) {
            doc.setStatus(STATUS_DRAFT);
        }
        Long userId = AuthInterceptor.getCurrentUserId();
        doc.setAuthorId(userId);
        if (doc.getAuthorName() == null || doc.getAuthorName().isEmpty()) {
            // 后端兜底填真实用户名（JWT 中解析），禁止把 userId 当姓名落库
            doc.setAuthorName(userId != null ? AuthInterceptor.getCurrentUsername() : null);
        }
        if (doc.getViewCount() == null) {
            doc.setViewCount(0);
        }
        boolean ok = save(doc);
        if (ok) {
            writeVersion(doc, userId);
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateDocument(KbDocument doc) {
        KbDocument old = getById(doc.getId());
        if (old == null) {
            throw new BusinessException("文档不存在");
        }
        // 归属校验：仅作者或持删除权限（管理口径，与 deleteDocument 一致）的用户可改他人文档，
        // 防止任何持 kb:document:edit 的人改别人的文档
        Long userId = AuthInterceptor.getCurrentUserId();
        boolean isOwner = userId != null && userId.equals(old.getAuthorId());
        boolean isAdmin = userId != null && permissionService.hasPermission(userId, "kb:document:delete");
        if (!isOwner && !isAdmin) {
            throw new BusinessException("无权限编辑该文档");
        }
        // 更新前快照：写入旧内容副本（operator 为当前用户）
        writeVersion(old, userId);
        return updateById(doc);
    }

    @Override
    public boolean deleteDocument(Long id, Long userId) {
        KbDocument doc = getById(id);
        if (doc == null) {
            throw new BusinessException("文档不存在");
        }
        boolean isOwner = userId.equals(doc.getAuthorId());
        boolean isAdmin = permissionService.hasPermission(userId, "kb:document:delete");
        if (!isOwner && !isAdmin) {
            throw new BusinessException("无权限删除该文档");
        }
        return removeById(id);
    }

    @Override
    public KbDocument viewDocument(Long id, String viewerKey) {
        KbDocument doc = getById(id);
        if (doc == null) {
            throw new BusinessException("文档不存在");
        }
        viewCountBuffer.recordView(id, viewerKey);
        return doc;
    }

    /**
     * 每分钟把浏览增量批量回写。tryBeginFlush 保证上一轮未结束时本轮直接跳过；
     * drainAll 与 UPDATE 之间的重启窗口最多丢 1 分钟增量，浏览量场景可接受
     */
    @Override
    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void flushViewCounts() {
        if (!viewCountBuffer.tryBeginFlush()) {
            return;
        }
        try {
            Map<Long, Long> pending = viewCountBuffer.drainAll();
            if (pending.isEmpty()) {
                return;
            }
            pending.forEach((docId, delta) ->
                    lambdaUpdate()
                            .eq(KbDocument::getId, docId)
                            .setSql("view_count = view_count + " + delta)
                            .update());
            log.info("浏览量批量回写完成: {} 个文档, {} 次", pending.size(),
                    pending.values().stream().mapToLong(Long::longValue).sum());
        } finally {
            viewCountBuffer.endFlush();
        }
    }

    /**
     * 写版本快照：version_no = 现有最大 + 1（首版为 1）
     *
     * <p>两把锁缺一不可：文档行 FOR UPDATE 串行化同一文档的并发保存；
     * MAX 用 FOR UPDATE 锁定读穿透可重复读快照——若用普通 SELECT，
     * 后到的事务在等锁期间已建立快照，仍会读到旧 max 而重复取号撞
     * uk_doc_version。相比捕获唯一键冲突重试，行锁方案无异常路径且版本号严格连续。</p>
     */
    private void writeVersion(KbDocument doc, Long operatorId) {
        baseMapper.selectByIdForUpdate(doc.getId());
        KbDocumentVersion version = new KbDocumentVersion();
        version.setDocId(doc.getId());
        version.setTitle(doc.getTitle());
        version.setCategoryId(doc.getCategoryId());
        version.setContent(doc.getContent());
        version.setOperatorId(operatorId);
        version.setOperatorName(operatorId != null ? AuthInterceptor.getCurrentUsername() : null);
        version.setVersionNo(nextVersionNo(doc.getId()));
        versionService.save(version);
    }

    /** 文档当前最大版本号 + 1（锁定读，无历史时从 1 开始） */
    private int nextVersionNo(Long docId) {
        Integer max = versionMapper.selectMaxVersionNoForUpdate(docId);
        return max == null ? 1 : max + 1;
    }
}