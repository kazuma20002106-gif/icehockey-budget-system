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
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take6 NG-27是正: 削除が利用者の確認表示時点のedit_versionを版照合することを検証する。
 * 画面Aで確認を表示→画面Bが先に活動を更新しcommit→Aが古い版のまま削除を送ると、更新後の
 * データを無条件に消さず安全停止しなければならない（版照合なしのprojectMapper.delete直呼びは不採用）。
 */
@SpringBootTest
@Transactional
class ProjectServiceNg27VersionedDeleteTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    /**
     * Cycle21SafetyAndTransactionTestと同じ理由: bulkDeleteProjectsWithVersionCheck()の
     * @Transactionalはテストクラス外側の@Transactionalと同じ物理トランザクションに合流するため、
     * 例外発生前に実行済みのDELETE（id1）は、外側トランザクションが終わるまで実際には
     * ROLLBACKされず、同一トランザクション内では「消えた」まま読めてしまう。本番の呼び出しでは
     * このメソッド自体が最外周の境界になるため、それをPROPAGATION_REQUIRES_NEWの独立した
     * 物理トランザクションで再現し、本当にROLLBACKされることを検証する。
     */
    private void runInNewTransactionExpectingRollback(Runnable action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.execute(status -> {
            action.run();
            return null;
        });
    }

    @Test
    void deleteWithCurrentVersion_succeeds() {
        int id = createProject();
        int currentVersion = projectMapper.findById(id).getEditVersion();

        projectService.deleteProjectWithVersionCheck(id, currentVersion);

        assertNull(projectMapper.findById(id));
    }

    @Test
    void deleteWithStaleVersion_isRejected_rowSurvives() {
        int id = createProject();
        int staleVersion = projectMapper.findById(id).getEditVersion();
        // 画面Bに相当する先行更新: 版が1進む
        Project p = projectMapper.findById(id);
        p.setEditVersion(staleVersion);
        projectMapper.updateWithVersionCheck(p);

        assertThrows(ConcurrentEditConflictException.class,
                () -> projectService.deleteProjectWithVersionCheck(id, staleVersion));
        assertNotNull(projectMapper.findById(id), "版不一致の削除で行が消えてはならない");
    }

    @Test
    void deleteWithNullVersion_isRejected() {
        int id = createProject();

        assertThrows(ConcurrentEditConflictException.class,
                () -> projectService.deleteProjectWithVersionCheck(id, null));
        assertNotNull(projectMapper.findById(id));
    }

    @Test
    void bulkDelete_allCurrentVersions_succeeds() {
        int id1 = createProject();
        int id2 = createProject();

        projectService.bulkDeleteProjectsWithVersionCheck(
                List.of(id1, id2),
                List.of(projectMapper.findById(id1).getEditVersion(), projectMapper.findById(id2).getEditVersion()));

        assertNull(projectMapper.findById(id1));
        assertNull(projectMapper.findById(id2));
    }

    @Test
    void bulkDelete_duplicateProjectId_isRejected_rowSurvives() {
        // Dex(P4) Take7 NG-32是正: 同じIDが複数回届いた場合（古い版と新しい版が混在する改ざん等）、
        // 以前はMap.putの後勝ちで静かに潰れて削除処理へ進んでいた。今は検出して一切削除しない。
        int id = createProject();
        int currentVersion = projectMapper.findById(id).getEditVersion();

        assertThrows(ConcurrentEditConflictException.class,
                () -> projectService.bulkDeleteProjectsWithVersionCheck(
                        List.of(id, id), List.of(0, currentVersion)));

        assertNotNull(projectMapper.findById(id), "重複ID検出時はどの行も削除してはならない");
    }

    @Test
    void bulkDelete_nullEditVersionEntry_isRejected() {
        int id = createProject();

        assertThrows(ConcurrentEditConflictException.class,
                () -> projectService.bulkDeleteProjectsWithVersionCheck(
                        java.util.Collections.singletonList(id),
                        java.util.Collections.singletonList(null)));

        assertNotNull(projectMapper.findById(id));
    }

    @Test
    void bulkDelete_sizeMismatch_isRejected() {
        int id1 = createProject();
        int id2 = createProject();

        assertThrows(ConcurrentEditConflictException.class,
                () -> projectService.bulkDeleteProjectsWithVersionCheck(
                        List.of(id1, id2), List.of(projectMapper.findById(id1).getEditVersion())));

        assertNotNull(projectMapper.findById(id1));
        assertNotNull(projectMapper.findById(id2));
    }

    @Test
    void bulkDelete_oneStaleVersion_rollsBackBoth() {
        // このテストはbulkDeleteProjectsWithVersionCheck()内で先に成功するid1のDELETEが
        // 「本当にROLLBACKされたか」を検証するため、テストクラス外側の@Transactionalには頼らず、
        // セットアップ・実行・検証・後始末をそれぞれ独立した物理トランザクションでコミットする
        // （Cycle21SafetyAndTransactionTestと同じ理由。runInNewTransactionExpectingRollbackのJavadoc参照）。
        int id1 = runInNewTransaction(this::createProject);
        int id2 = runInNewTransaction(this::createProject);
        try {
            int staleVersion2 = runInNewTransaction(() -> projectMapper.findById(id2).getEditVersion());
            runInNewTransaction(() -> {
                Project p2 = projectMapper.findById(id2);
                p2.setEditVersion(staleVersion2);
                projectMapper.updateWithVersionCheck(p2); // id2だけ先に更新され版が進む
                return null;
            });

            int currentVersion1 = runInNewTransaction(() -> projectMapper.findById(id1).getEditVersion());
            List<Integer> ids = List.of(id1, id2);
            List<Integer> versions = List.of(currentVersion1, staleVersion2); // id2は古い版のまま

            assertThrows(ConcurrentEditConflictException.class,
                    () -> runInNewTransactionExpectingRollback(
                            () -> projectService.bulkDeleteProjectsWithVersionCheck(ids, versions)));

            // id2が競合したため、先に処理されたid1のDELETEも含めて物理的にROLLBACKされ、
            // 両方とも残っていなければならない（一括削除は1件でも競合すれば他行も消さない契約）。
            assertNotNull(runInNewTransaction(() -> projectMapper.findById(id1)),
                    "一括削除は1件でも競合すれば他行もロールバックしなければならない");
            assertNotNull(runInNewTransaction(() -> projectMapper.findById(id2)));
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(id1);
                projectMapper.delete(id2);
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
