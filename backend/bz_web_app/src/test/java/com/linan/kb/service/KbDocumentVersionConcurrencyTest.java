package com.linan.kb.service;

import com.linan.core.security.interceptor.AuthInterceptor;
import com.linan.kb.entity.KbDocument;
import com.linan.web.BareZenApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 知识文档版本号并发测试（真实 MySQL barezen_test 库）。
 *
 * <p>核心验证：两个线程并发保存同一文档时，FOR UPDATE 行锁使版本号
 * 分配串行化，不撞 uk_doc_version、不出现 500、版本号严格连续。</p>
 */
@SpringBootTest(classes = BareZenApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DisplayName("知识库版本号并发测试")
class KbDocumentVersionConcurrencyTest {

    private static final long DOC_ID = 999001L;

    @Autowired
    private IKbDocumentService documentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM kb_document_version WHERE doc_id = ?", DOC_ID);
        jdbcTemplate.update("DELETE FROM kb_document WHERE id = ?", DOC_ID);
        AuthInterceptor.clearCurrentUser();
    }

    @BeforeEach
    void setCurrentUser() throws Exception {
        // updateDocument 有归属校验：以作者身份执行（并发 worker 线程需自行设置，普通 ThreadLocal 不继承）
        java.lang.reflect.Field field = com.linan.core.security.interceptor.AuthInterceptor.class
                .getDeclaredField("currentUserIdHolder");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.lang.ThreadLocal<Object> tl = (java.lang.ThreadLocal<Object>) field.get(null);
        tl.set(7L);
        userHolder = tl;
    }

    private java.lang.ThreadLocal<Object> userHolder;

    private void seedDocument() {
        jdbcTemplate.update(
                "INSERT INTO kb_document (id, title, category, content, status, view_count, del_flag, author_id) "
                        + "VALUES (?, '并发测试文档', 'general', 'v0', '0', 0, 0, 7) "
                        + "ON DUPLICATE KEY UPDATE title = VALUES(title), author_id = 7",
                DOC_ID);
    }

    @Test
    @DisplayName("两线程并发保存同一文档：都成功且版本号不重复")
    void concurrentSaves_produceDistinctVersionNumbers() throws Exception {
        seedDocument();
        int threads = 2;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        ConcurrentLinkedQueue<String> failures = new ConcurrentLinkedQueue<>();

        for (int i = 0; i < threads; i++) {
            final int seq = i;
            pool.submit(() -> {
                userHolder.set(7L);
                try {
                    start.await();
                    KbDocument doc = new KbDocument();
                    doc.setId(DOC_ID);
                    doc.setTitle("并发测试文档");
                    doc.setCategory("general");
                    doc.setContent("并发写入-" + seq);
                    if (!documentService.updateDocument(doc)) {
                        failures.add("thread-" + seq + " updateDocument 返回 false");
                    }
                } catch (Exception e) {
                    failures.add("thread-" + seq + " " + e.getClass().getSimpleName() + ": " + e.getMessage());
                } finally {
                    userHolder.remove();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));

        assertTrue(failures.isEmpty(), "并发保存不应失败: " + failures);
        Set<Integer> versions = Set.copyOf(
                jdbcTemplate.queryForList("SELECT version_no FROM kb_document_version WHERE doc_id = ?", Integer.class, DOC_ID));
        assertEquals(threads, versions.size(), "版本号不应重复: " + versions);
        assertEquals(Set.of(1, 2), versions);
    }

    @Test
    @DisplayName("单线程连续保存：版本号连续递增")
    void sequentialSaves_produceContinuousVersionNumbers() {
        seedDocument();

        for (int i = 1; i <= 3; i++) {
            KbDocument doc = new KbDocument();
            doc.setId(DOC_ID);
            doc.setTitle("并发测试文档");
            doc.setCategory("general");
            doc.setContent("顺序写入-" + i);
            AtomicReference<Boolean> ok = new AtomicReference<>(false);
            ok.set(documentService.updateDocument(doc));
            assertTrue(ok.get());
        }

        List<Integer> versions = jdbcTemplate.queryForList(
                "SELECT version_no FROM kb_document_version WHERE doc_id = ? ORDER BY version_no", Integer.class, DOC_ID);
        assertEquals(List.of(1, 2, 3), versions);
    }
}
