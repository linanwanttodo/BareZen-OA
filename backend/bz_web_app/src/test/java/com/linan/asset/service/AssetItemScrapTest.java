package com.linan.asset.service;

import com.linan.asset.entity.AssetItem;
import com.linan.core.common.exception.BusinessException;
import com.linan.web.BareZenApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 资产报废状态流转测试
 *
 * <p>报废必须是条件更新（在库/维修中 -> 报废），且不允许对借用中的资产报废，
 * 否则会留下无主的借用中记录。</p>
 */
@SpringBootTest(classes = BareZenApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Transactional
@DisplayName("资产报废状态流转")
class AssetItemScrapTest {

    @Autowired
    private IAssetItemService assetService;

    @Test
    @DisplayName("在库资产可报废，状态置 3 并写入报废日期")
    void scrap_inStock_success() {
        AssetItem item = newItem("0");
        assetService.save(item);

        assetService.scrapAsset(item.getId());

        AssetItem after = assetService.getById(item.getId());
        assertEquals("3", after.getStatus());
        assertNotNull(after.getScrapDate());
    }

    @Test
    @DisplayName("维修中的资产也可报废")
    void scrap_inRepair_success() {
        AssetItem item = newItem("2");
        assetService.save(item);

        assetService.scrapAsset(item.getId());

        assertEquals("3", assetService.getById(item.getId()).getStatus());
    }

    @Test
    @DisplayName("借用中的资产拒绝报废，避免留下孤儿借用记录")
    void scrap_borrowed_rejected() {
        AssetItem item = newItem("1");
        item.setHolderName("张三");
        assetService.save(item);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> assetService.scrapAsset(item.getId()));

        assertTrue(ex.getMessage().contains("借用中"), "实际提示: " + ex.getMessage());
        assertEquals("1", assetService.getById(item.getId()).getStatus());
    }

    @Test
    @DisplayName("已报废资产重复报废被拒绝")
    void scrap_alreadyScrapped_rejected() {
        AssetItem item = newItem("3");
        assetService.save(item);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> assetService.scrapAsset(item.getId()));

        assertTrue(ex.getMessage().contains("已报废"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("资产不存在时抛业务异常")
    void scrap_notExists_rejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> assetService.scrapAsset(999999L));

        assertTrue(ex.getMessage().contains("资产不存在"), "实际提示: " + ex.getMessage());
    }

    private AssetItem newItem(String status) {
        AssetItem item = new AssetItem();
        item.setAssetNo("TEST-" + UUID.randomUUID().toString().substring(0, 8));
        item.setAssetName("报废测试资产");
        item.setStatus(status);
        return item;
    }
}
