package com.linan.web.scheduler;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.linan.core.common.lock.SchedulerLockUtil;
import com.linan.core.storage.FileStorage;
import com.linan.system.entity.SysFile;
import com.linan.system.service.ISysFileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 孤儿文件巡检
 *
 * <p>每天 04:00 扫描 local 存储的业务文件记录，找出「记录存在但物理文件缺失」
 * 的悬挂数据并记 WARN。只记录不处理——物理文件补传不可能自动化，
 * 修复手段是把对应记录移入回收目录或由管理员确认后删除。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysFileOrphanInspector {

    /** 分布式锁 key：多实例部署时仅一个实例巡检 */
    private static final String LOCK_KEY = "scheduler:lock:sys_file_orphan";

    /** 锁持有时间（秒） */
    private static final long LOCK_EXPIRE_SECONDS = 300;

    /** 单次巡检最多上报的缺失明细条数，防止极端情况下日志刷屏 */
    private static final int MAX_REPORT = 200;

    private final ISysFileService fileService;

    private final FileStorage storage;

    private final SchedulerLockUtil lockUtil;

    @Scheduled(cron = "0 0 4 * * ?", zone = "Asia/Shanghai")
    public void inspectOrphanFiles() {
        String token = lockUtil.tryLock(LOCK_KEY, LOCK_EXPIRE_SECONDS);
        if (token == null) {
            log.debug("孤儿文件巡检已被其他实例抢占，跳过本次执行");
            return;
        }
        try {
            List<SysFile> files = fileService.list(new LambdaQueryWrapper<SysFile>()
                    .eq(SysFile::getIsFolder, 0)
                    .eq(SysFile::getStorageType, "local")
                    .select(SysFile::getId, SysFile::getFilePath, SysFile::getOriginalName));

            List<String> missing = new ArrayList<>();
            for (SysFile file : files) {
                String path = file.getFilePath();
                if (path == null || path.isBlank()) {
                    continue;
                }
                if (!storage.exists(path)) {
                    missing.add(file.getId() + ":" + file.getOriginalName() + ":" + path);
                    if (missing.size() >= MAX_REPORT) {
                        break;
                    }
                }
            }
            if (!missing.isEmpty()) {
                log.warn("孤儿文件巡检：{} 条记录存在但物理文件缺失（超过 {} 条已截断）: {}",
                        missing.size(), MAX_REPORT, missing);
            } else {
                log.info("孤儿文件巡检完成：{} 条 local 文件记录全部正常", files.size());
            }
        } finally {
            lockUtil.release(LOCK_KEY, token);
        }
    }
}
