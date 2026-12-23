package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P2) cycle_46_concurrency_contract / P4 Take4 NG-19是正の検証。
 * projectsに楽観版(edit_version)を追加し、保存前にクライアントが表示時に受け取った版を送り返させ、
 * 同一トランザクションで「UPDATE ... WHERE id=? AND edit_version=?」かつ版を一度だけ進める形でのみ
 * 更新を許可する（ProjectService.saveProject / ProjectMapper.updateWithVersionCheck）。
 */
@SpringBootTest
class ProjectServiceNg19ConcurrencyTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbcTemplate;

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    @Test
    @Transactional
    void correctVersionSequence_incrementsAndSucceeds() {
        int projectId = createProject();
        Project afterCreate = projectMapper.findById(projectId);
        assertEquals(0, afterCreate.getEditVersion(), "新規insertの初期版は0のはず");

        Project p1 = projectMapper.findById(projectId);
        p1.setLocationVenue("1回目変更後会場");
        projectService.saveProject(p1, new ProjectSummaryExpense(), List.of(), List.of(), 18);
        Project after1 = projectMapper.findById(projectId);
        assertEquals(1, after1.getEditVersion(), "正常な保存1回ごとに版が1進むはず");
        assertEquals("1回目変更後会場", after1.getLocationVenue());

        Project p2 = projectMapper.findById(projectId); // 最新版(1)を読み直してから2回目を保存
        p2.setLocationVenue("2回目変更後会場");
        projectService.saveProject(p2, new ProjectSummaryExpense(), List.of(), List.of(), 18);
        Project after2 = projectMapper.findById(projectId);
        assertEquals(2, after2.getEditVersion());
        assertEquals("2回目変更後会場", after2.getLocationVenue());
    }

    @Test
    @Transactional
    void staleVersion_isRejected_andDataUnchanged() {
        int projectId = createProject();
        Project stale = projectMapper.findById(projectId); // 版0を保持したまま
        stale.setLocationVenue("古い版からの変更");

        // 他の保存が先に行われ、版が0→1へ進んでいる状態を模す
        Project winner = projectMapper.findById(projectId);
        winner.setLocationVenue("先に保存された会場");
        projectService.saveProject(winner, new ProjectSummaryExpense(), List.of(), List.of(), 18);

        // staleはまだ版0のまま保存しようとする(2画面のうち後から保存しようとした側)
        assertThrows(ConcurrentEditConflictException.class, () ->
                projectService.saveProject(stale, new ProjectSummaryExpense(), List.of(), List.of(), 18));

        Project after = projectMapper.findById(projectId);
        assertEquals("先に保存された会場", after.getLocationVenue(),
                "版が古い保存は拒否され、先に成功した保存の内容が消えてはならない");
        assertEquals(1, after.getEditVersion());
    }

    @Test
    @Transactional
    void missingVersionOnExistingProject_isRejected() {
        int projectId = createProject();
        Project p = projectMapper.findById(projectId);
        p.setEditVersion(null); // 版情報を持たない旧画面・直接呼出を模す
        p.setLocationVenue("版なし変更");

        assertThrows(ConcurrentEditConflictException.class, () ->
                projectService.saveProject(p, new ProjectSummaryExpense(), List.of(), List.of(), 18));

        // Dex(P4) NG-19検証時の留意: 版欠落で例外を投げる経路はUPDATE文を一切発行しないため、
        // MyBatisのセッション内一次キャッシュがflushされず、同一トランザクション内で
        // projectMapper.findById()を呼び直しても、直前にp自身を書き換えたのと同一のJavaオブジェクト
        // 参照が返ってしまい、実DB値の検証にならない。このテストは未コミットのまま(@Transactional
        // によるロールバック待ち)なので、別物理トランザクションでの再読取りも使えない(他コネクション
        // からは未コミット行が見えない)。MyBatisのキャッシュを経由しないJdbcTemplateで同一コネクション
        // 内の実テーブル値を直接確認する。
        String venueInDb = jdbcTemplate.queryForObject(
                "SELECT location_venue FROM projects WHERE id = ?", String.class, projectId);
        assertNotEquals("版なし変更", venueInDb);
    }

    /**
     * Dex(P2) cycle_46_concurrency_contract 受入試験4-2: 同じ初期版を持つ2つの物理トランザクション
     * (別スレッド・別DBコネクション)でCyclicBarrierを使って保存呼び出しの開始をほぼ同時に揃え、
     * 成功1・競合1、ロールバック、最終値が勝者の完全な状態であることを実証する。
     * 単一@Transactional内でのモック的な検証では代替できないため、実際に2スレッドから
     * 同じProjectServiceのBeanへ同時にアクセスする。
     */
    @Test
    void twoPhysicalTransactions_sameInitialVersion_onlyOneSucceeds() throws Exception {
        int projectId = runInNewTransaction(this::createProject);
        Project base = runInNewTransaction(() -> projectMapper.findById(projectId));
        assertEquals(0, base.getEditVersion());

        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<String> taskA = () -> attemptSave(projectId, base.getEditVersion(), "A側会場", barrier);
            Callable<String> taskB = () -> attemptSave(projectId, base.getEditVersion(), "B側会場", barrier);

            Future<String> fa = pool.submit(taskA);
            Future<String> fb = pool.submit(taskB);
            String resultA = fa.get(15, TimeUnit.SECONDS);
            String resultB = fb.get(15, TimeUnit.SECONDS);

            long successCount = java.util.stream.Stream.of(resultA, resultB).filter("OK"::equals).count();
            long conflictCount = java.util.stream.Stream.of(resultA, resultB).filter("CONFLICT"::equals).count();
            assertEquals(1, successCount, "同じ初期版からの同時保存は片方だけ成功するはず");
            assertEquals(1, conflictCount, "もう片方は競合として検出されるはず");

            Project after = runInNewTransaction(() -> projectMapper.findById(projectId));
            assertEquals(1, after.getEditVersion(), "勝者1回分だけ版が進んでいるはず");
            assertTrue(after.getLocationVenue().equals("A側会場") || after.getLocationVenue().equals("B側会場"));
            String winnerVenue = "OK".equals(resultA) ? "A側会場" : "B側会場";
            assertEquals(winnerVenue, after.getLocationVenue(), "最終値は勝者側の完全な内容であるはず");
        } finally {
            pool.shutdownNow();
            runInNewTransaction(() -> { projectMapper.delete(projectId); return null; });
        }
    }

    private String attemptSave(int projectId, int baseVersion, String venue, CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS); // 両スレッドの保存呼び出し開始をほぼ同時に揃える
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // Dex(P4) NG-19検証時の留意: ConcurrentEditConflictExceptionはsaveProject()の@Transactional
        // (REQUIRED)を通じて、このTransactionTemplateが開始した物理トランザクションをrollback-only化
        // する。その例外をこの中でcatchして握りつぶすと、TransactionTemplateが(rollback-only状態のまま)
        // コミットを試みてUnexpectedRollbackExceptionになる。例外はtransaction境界の外まで伝播させ、
        // ロールバックさせたうえでここでcatchする。
        try {
            runInNewTransaction(() -> {
                Project p = new Project();
                p.setId(projectId);
                p.setName("NG19並行テスト事業");
                p.setBudgetTypeId(1);
                p.setTargetCategory("成年男子");
                p.setEventDate(LocalDate.now());
                p.setLocationVenue(venue);
                p.setLocationAccommodation("宿泊なし");
                p.setEditVersion(baseVersion);
                projectService.saveProject(p, new ProjectSummaryExpense(), List.of(), List.of(), 18);
                return null;
            });
            return "OK";
        } catch (ConcurrentEditConflictException e) {
            return "CONFLICT";
        }
    }

    @Test
    @Transactional
    void printedStatusUpdate_alsoAdvancesVersion_soStaleFormSaveIsRejected() {
        int projectId = createProject();
        Project opened = projectMapper.findById(projectId); // 編集フォームを開いた時点(版0)

        // 別経路(出力画面の一括印刷状態更新)が先に版を進める
        projectService.updatePrintedStatusAtomic(List.of(projectId), true);
        Project afterPrint = projectMapper.findById(projectId);
        assertEquals(1, afterPrint.getEditVersion(),
                "印刷ステータス変更も活動本体の版を進め、編集フォームの保存が古い版からの保存と" +
                        "同じ扱いで安全に競合検出されるようにする（Dex契約2項）");

        opened.setLocationVenue("古い版のまま保存しようとした変更");
        assertThrows(ConcurrentEditConflictException.class, () ->
                projectService.saveProject(opened, new ProjectSummaryExpense(), List.of(), List.of(), 18));
    }

    // ===== ヘルパー =====

    private int createProject() {
        Project p = new Project();
        p.setName("NG19テスト事業");
        p.setBudgetTypeId(1);
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.now());
        p.setLocationVenue("テスト会場");
        p.setLocationAccommodation("宿泊なし");
        projectMapper.insert(p);
        return p.getId();
    }
}
