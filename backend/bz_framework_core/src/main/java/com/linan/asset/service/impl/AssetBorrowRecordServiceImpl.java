package com.linan.asset.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.linan.asset.entity.AssetBorrowRecord;
import com.linan.asset.mapper.AssetBorrowRecordMapper;
import com.linan.asset.service.IAssetBorrowRecordService;
import com.linan.core.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 资产借用记录服务实现
 *
 * @author BareZen Team
 */
@Service
@RequiredArgsConstructor
public class AssetBorrowRecordServiceImpl
        extends ServiceImpl<AssetBorrowRecordMapper, AssetBorrowRecord>
        implements IAssetBorrowRecordService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String STATUS_BORROWING = "0";
    private static final String STATUS_RETURNED = "1";

    @Override
    public List<AssetBorrowRecord> listByAssetId(Long assetId) {
        return list(new LambdaQueryWrapper<AssetBorrowRecord>()
                .eq(AssetBorrowRecord::getAssetId, assetId)
                .orderByDesc(AssetBorrowRecord::getBorrowTime));
    }

    @Override
    public List<AssetBorrowRecord> listByBorrowerId(Long borrowerId) {
        return list(new LambdaQueryWrapper<AssetBorrowRecord>()
                .eq(AssetBorrowRecord::getBorrowerId, borrowerId)
                .orderByDesc(AssetBorrowRecord::getBorrowTime));
    }

    @Override
    public List<AssetBorrowRecord> listActiveBorrows() {
        return list(new LambdaQueryWrapper<AssetBorrowRecord>()
                .eq(AssetBorrowRecord::getStatus, STATUS_BORROWING)
                .orderByAsc(AssetBorrowRecord::getExpectReturnTime));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean returnAsset(Long id) {
        AssetBorrowRecord record = getById(id);
        if (record == null) {
            throw new BusinessException("借用记录不存在");
        }
        if (STATUS_RETURNED.equals(record.getStatus())) {
            throw new BusinessException("该资产已归还");
        }

        return update(new LambdaUpdateWrapper<AssetBorrowRecord>()
                .eq(AssetBorrowRecord::getId, id)
                .set(AssetBorrowRecord::getStatus, STATUS_RETURNED)
                .set(AssetBorrowRecord::getReturnTime, LocalDateTime.now().format(FMT)));
    }
}