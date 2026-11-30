package com.linan.kb.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.linan.core.common.annotation.OperLog;
import com.linan.core.common.api.PageResult;
import com.linan.core.common.api.Result;
import com.linan.core.common.util.DigestUtil;
import com.linan.core.common.util.IpUtil;
import com.linan.core.security.RequirePermission;
import com.linan.core.security.interceptor.AuthInterceptor;
import com.linan.kb.entity.KbDocument;
import com.linan.kb.entity.KbDocumentVersion;
import com.linan.kb.service.IKbDocumentService;
import com.linan.kb.service.IKbDocumentVersionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;

/**
 * 知识文档 Controller
 *
 * <p>仅做参数绑定与 {@link Result} 委托；版本快照、作者兜底、浏览量自增、删除双轨校验
 * 等规则下沉至 {@link IKbDocumentService}。</p>
 *
 * @author BareZen Team
 */
@Tag(name = "知识文档", description = "知识库 - 文档沉淀")
@RestController
@RequestMapping("/api/kb/v1/documents")
@RequiredArgsConstructor
public class KbDocumentController {

    private final IKbDocumentService documentService;
    private final IpUtil ipUtil;
    private final IKbDocumentVersionService versionService;

    /**
     * 条件分页查询
     */
    @RequirePermission("kb:document:list")
    @Operation(summary = "分页查询知识文档")
    @GetMapping("/page")
    public Result<PageResult<KbDocument>> list(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String status) {

        Page<KbDocument> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<KbDocument> wrapper = new LambdaQueryWrapper<>();
        if (title != null && !title.isEmpty()) {
            wrapper.like(KbDocument::getTitle, title);
        }
        if (category != null && !category.isEmpty()) {
            wrapper.eq(KbDocument::getCategory, category);
        }
        if (categoryId != null) {
            wrapper.eq(KbDocument::getCategoryId, categoryId);
        }
        if (status != null && !status.isEmpty()) {
            wrapper.eq(KbDocument::getStatus, status);
        }
        wrapper.orderByDesc(KbDocument::getCreateTime);
        IPage<KbDocument> result = documentService.page(page, wrapper);
        return Result.page(result);
    }

    /**
     * 新增文档（作者自动填充为当前登录用户；首版即生成版本 v1）
     */
    @Operation(summary = "新增知识文档")
    @OperLog(title = "知识文档", businessType = 1)
    @RequirePermission("kb:document:add")
    @PostMapping
    public Result<Void> save(@Valid @RequestBody KbDocument doc) {
        boolean ok = documentService.createDocument(doc);
        return ok ? Result.success(null) : Result.error("新增失败");
    }

    /**
     * 更新文档（更新前先写当前内容版本快照，保证历史可回溯）
     */
    @Operation(summary = "修改知识文档")
    @OperLog(title = "知识文档", businessType = 2)
    @RequirePermission("kb:document:edit")
    @PutMapping
    public Result<Void> update(@Valid @RequestBody KbDocument doc) {
        documentService.updateDocument(doc);
        return Result.success(null);
    }

    /**
     * 文档版本历史（version_no 倒序，最新在前）
     */
    @Operation(summary = "查询文档版本历史")
    @RequirePermission("kb:document:list")
    @GetMapping("/{id}/versions")
    public Result<PageResult<KbDocumentVersion>> versions(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        Page<KbDocumentVersion> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<KbDocumentVersion> wrapper = new LambdaQueryWrapper<KbDocumentVersion>()
                .eq(KbDocumentVersion::getDocId, id)
                .orderByDesc(KbDocumentVersion::getVersionNo);
        IPage<KbDocumentVersion> result = versionService.page(page, wrapper);
        return Result.page(result);
    }

    /**
     * 删除文档（作者本人 OR 持删除权限，双轨校验在 service 内进行）
     */
    @Operation(summary = "删除知识文档")
    @OperLog(title = "知识文档", businessType = 3)
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        Long userId = AuthInterceptor.getCurrentUserId();
        if (userId == null) {
            return Result.error("请先登录");
        }
        documentService.deleteDocument(id, userId);
        return Result.success(null);
    }

    /**
     * 文档详情（浏览量经去重缓冲累计，由定时任务批量回写）
     */
    @RequirePermission("kb:document:list")
    @Operation(summary = "查询文档详情")
    @GetMapping("/{id}")
    public Result<KbDocument> getById(@PathVariable Long id, HttpServletRequest request) {
        String viewerKey = buildViewerKey(request);
        return Result.success(documentService.viewDocument(id, viewerKey));
    }

    /**
     * 登录用户按用户 ID 去重，未登录（理论不可达）按 IP 摘要去重
     */
    private String buildViewerKey(HttpServletRequest request) {
        Long userId = AuthInterceptor.getCurrentUserId();
        if (userId != null) {
            return "u" + userId;
        }
        String ip = ipUtil.getClientIp(request);
        return "ip" + DigestUtil.sha256Hex(ip).substring(0, 16);
    }

    /**
     * 发布/下线文档
     */
    @Operation(summary = "发布/下线文档")
    @OperLog(title = "知识文档", businessType = 2)
    @RequirePermission("kb:document:edit")
    @PutMapping("/{id}/status/{status}")
    public Result<Void> changeStatus(@PathVariable Long id, @PathVariable String status) {
        // 状态白名单：仅允许草稿(0)/已发布(1)，拒绝任意字符串写入，避免脏状态落库
        if (!"0".equals(status) && !"1".equals(status)) {
            return Result.error("非法的文档状态值");
        }
        KbDocument doc = new KbDocument();
        doc.setId(id);
        doc.setStatus(status);
        boolean ok = documentService.updateById(doc);
        return ok ? Result.success(null) : Result.error("状态切换失败");
    }
}