package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take9 NG-35是正: 一覧画面の1件AJAX印刷状態トグル(/activity/print-status)が、
 * クライアントが保持しているedit_versionと一致する場合のみ更新することを検証する。
 * 画面Aが版0を表示したまま、別画面Bが先に活動を更新してcommitし版を進めた場合、Aのトグルは
 * 無条件に版を進めてはならず、Bの変更を確認せずに追認してしまう（Dexが指摘した具体的な
 * 競合順序）ことを防ぐ。
 */
@SpringBootTest
class ProjectServiceNg35PrintStatusVersionCheckTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    @Transactional
    void toggleWithCurrentVersion_succeeds_andReturnsNewVersion() {
        int id = createProject();
        int currentVersion = projectMapper.findById(id).getEditVersion();

        int newVersion = projectService.updatePrintedStatusWithVersionCheck(id, true, currentVersion);

        assertEquals(currentVersion + 1, newVersion);
        Project reloaded = projectMapper.findById(id);
        assertTrue(reloaded.getIsPrinted());
        assertEquals(newVersion, reloaded.getEditVersion());
    }

    @Test
    @Transactional
    void toggleWithNullVersion_isRejected_isPrintedUnchanged() {
        int id = createProject();
        boolean beforePrinted = projectMapper.findById(id).getIsPrinted();

        assertThrows(ConcurrentEditConflictException.class,
                () -> projectService.updatePrintedStatusWithVersionCheck(id, !beforePrinted, null));

        Project reloaded = projectMapper.findById(id);
        assertEquals(beforePrinted, reloaded.getIsPrinted(), "版情報が欠落した更新は印刷状態を変更してはならない");
    }

    @Test
    void toggleAfterOtherScreenUpdatedFirst_isRejected_doesNotAdoptUnseenChange() {
        // Dex(P4) Take9 NG-35の具体的な競合順序を、PlatformTransactionManagerで独立した2つの
        // 物理トランザクションにより再現する（Cycle21SafetyAndTransactionTestと同じ理由で
        // 外側@Transactionalには頼らない。本番でも各リクエストが独立した物理トランザクション）。
        // 画面Aが版0を表示した後、画面Bが先に活動本体を更新してcommitし版を1へ進める。
        // Aはその更新を一切見ないまま、保持していた古い版0で印刷トグルを送る。
        int id = runInNewTransaction(this::createProject);
        try {
            int versionSeenByScreenA = runInNewTransaction(() -> projectMapper.findById(id).getEditVersion());

            runInNewTransaction(() -> {
                Project p = projectMapper.findById(id);
                p.setEditVersion(versionSeenByScreenA);
                p.setName("画面Bが更新した活動名");
                projectMapper.updateWithVersionCheck(p); // 画面B: 版が進む
                return null;
            });

            assertThrows(ConcurrentEditConflictException.class,
                    () -> runInNewTransaction(() ->
                            projectService.updatePrintedStatusWithVersionCheck(id, true, versionSeenByScreenA)));

            Project afterConflict = runInNewTransaction(() -> projectMapper.findById(id));
            assertFalse(afterConflict.getIsPrinted(),
                    "画面Aが見ていない画面Bの更新を、版不一致のまま追認して印刷状態を変更してはならない");
            assertEquals("画面Bが更新した活動名", afterConflict.getName(),
                    "画面Bの更新内容は維持されたままでなければならない");
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id);
                return null;
            });
        }
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    private int createProject() {
        Project p = new Project();
        p.setName("強化練習");
        p.setBudgetTypeId(1);
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.now());
        p.setLocationVenue("テスト会場");
        p.setLocationAccommodation("宿泊なし");
        projectMapper.insert(p);
        return p.getId();
    }
}
