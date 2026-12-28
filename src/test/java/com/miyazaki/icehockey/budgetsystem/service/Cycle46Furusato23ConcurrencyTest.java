package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Member;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.miyazaki.icehockey.budgetsystem.model.Project;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * NG-42是正（Dex(P4) `docs/handoff/P4_Rollback/cycle_46_furusato_form23.md`）: NG-39実装のF4要求
 * （Controller早期確認後に対象額が変わっても、Service内の検査と生成が同一の実トランザクション/
 * snapshotであること）を、2物理トランザクションによる実測で証明する。NG-40（Controllerの
 * 早期preflightとService呼び出しの間の競合）とは観点を分け、ここではService公開入口自身
 * （`buildAnnualPreview`/`exportAnnualClosingBook`）が、呼び出し時点の最新コミット済み状態を
 * 正しく参照すること（ExcelExportServiceNg28SnapshotIsolationTestと同じPlatformTransactionManager
 * 基盤を用いた、同一トランザクション内でのスナップショット固定）の両方を実証する。
 */
@SpringBootTest
class Cycle46Furusato23ConcurrencyTest {

    @Autowired private ExcelExportService excelExportService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private MemberMapper memberMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private BudgetAllocationMapper budgetAllocationMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    private int fiscalYear() {
        return LocalDate.now().getMonthValue() >= 4
                ? LocalDate.now().getYear() : LocalDate.now().getYear() - 1;
    }

    /**
     * NG-42・F4: Controller相当の早期preflightが通過した「後」に、別の独立した物理トランザクションが
     * ふるさとの新しい内示額をコミットした場合、Service公開入口自身（buildAnnualPreview）を
     * 呼び出すと、その呼び出し自身が新しいトランザクションを開始するため、最新のコミット済み状態
     * （＝問題あり）を正しく検出して安全停止することを実測する。これがNG-40の是正
     * （Controller側でもService呼び出し自体の例外を捕捉する）が必要かつ十分である根拠になる。
     */
    @Test
    void publicEntryPoints_reflectLatestCommittedState_notStalePreflightSnapshot() {
        int year = fiscalYear();
        Integer allocationId = null;
        try {
            List<Integer> ids = List.of();

            // Controller相当の早期preflight: この時点ではふるさとの問題データは存在しない。
            excelExportService.preflightForm23Compatibility(year, ids);

            // 別の独立した物理トランザクション（画面B相当）が、早期preflightの直後に
            // ふるさとの既知カテゴリ内示額をコミットする（様式2-3の例示行しかないため不適合）。
            runInNewTransaction(() -> {
                BudgetAllocation allocation = new BudgetAllocation();
                allocation.setFiscalYear(year);
                allocation.setBudgetTypeId(3);
                allocation.setTargetCategory("成年男子");
                allocation.setAllocatedAmount(70000L);
                budgetAllocationMapper.upsert(allocation);
                return null;
            });
            allocationId = budgetAllocationMapper.findOne(year, 3, "成年男子").getId();

            // buildAnnualPreview自身の呼び出しが、このメソッド自身の新しいトランザクションとして
            // 最新のコミット済み状態を参照し、同じ専用例外で安全停止することを確認する。
            ExcelExportService.AnnualSubmissionInfo info = new ExcelExportService.AnnualSubmissionInfo();
            assertThrows(ExcelExportService.Form23UnsupportedSectionException.class,
                    () -> excelExportService.buildAnnualPreview(year, ids, info),
                    "早期preflight通過「後」に別トランザクションでコミットされた不適合も、"
                            + "buildAnnualPreview自身の呼び出しが検出しなければならない");

            // exportAnnualClosingBookも同様（公開入口自身がその時点の最新状態を参照する）。
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertThrows(ExcelExportService.Form23UnsupportedSectionException.class,
                    () -> excelExportService.exportAnnualClosingBook(year, ids, info, out),
                    "exportAnnualClosingBook自身の呼び出しも、最新のコミット済み不適合を検出しなければならない");
        } finally {
            if (allocationId != null) {
                final int yr = year;
                runInNewTransaction(() -> {
                    BudgetAllocation reset = new BudgetAllocation();
                    reset.setFiscalYear(yr);
                    reset.setBudgetTypeId(3);
                    reset.setTargetCategory("成年男子");
                    reset.setAllocatedAmount(0L);
                    budgetAllocationMapper.upsert(reset);
                    return null;
                });
            }
        }
    }

    /**
     * NG-42・F4: ExcelExportServiceNg28SnapshotIsolationTestと同じ基盤を用い、様式2-3判定が実際に
     * 参照するbudget_allocationsに対して、1つの開いたままの物理トランザクション内での連続読取が、
     * その間に別トランザクションがコミットした変更を反映しないこと（REPEATABLE READによる
     * snapshot固定）を確認する。これが、buildAnnualClosingWorkbook内部での
     * preflightForm23Compatibility呼び出しと、直後のpopulateForm23の実書込みが、同一
     * @Transactional境界の中で常に同じ値を参照できる根拠である。
     */
    @Test
    void repeatableRead_withinSingleOpenTransaction_formAllocationLookupStaysConsistent() {
        int year = fiscalYear();
        try {
            // 他テスト(publicEntryPoints_...)と同一キーの衝突を避けるため、別カテゴリを使う。
            String category = "少年女子";

            DefaultTransactionDefinition def = new DefaultTransactionDefinition();
            def.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            TransactionStatus generationLikeTx = transactionManager.getTransaction(def);

            // preflight相当: このトランザクションでの最初のSELECTでsnapshotが固定される
            // （既存の値がnullであっても0件であっても、ここでの値を基準にする）。
            BudgetAllocation beforeRow = budgetAllocationMapper.findOne(year, 3, category);
            Long seenAtPreflight = beforeRow == null ? null : beforeRow.getAllocatedAmount();

            // 別の独立した物理トランザクション（画面B相当）が、preflightと実際の書込みの間に
            // 割り込んで、これまでと異なる金額へ内示額をコミットする。
            long concurrentAmount = (seenAtPreflight == null ? 0L : seenAtPreflight) + 80000L;
            runInNewTransaction(() -> {
                BudgetAllocation allocation = new BudgetAllocation();
                allocation.setFiscalYear(year);
                allocation.setBudgetTypeId(3);
                allocation.setTargetCategory(category);
                allocation.setAllocatedAmount(concurrentAmount);
                budgetAllocationMapper.upsert(allocation);
                return null;
            });

            // 実際の帳票生成相当: 同じ(まだ開いたままの)トランザクション内で再読込する。
            BudgetAllocation duringRow = budgetAllocationMapper.findOne(year, 3, category);
            Long seenDuringGeneration = duringRow == null ? null : duringRow.getAllocatedAmount();
            transactionManager.commit(generationLikeTx);

            assertEquals(seenAtPreflight, seenDuringGeneration,
                    "REPEATABLE READでは、同一トランザクション内の後続SELECTは、他トランザクションが"
                            + "この間にコミットした内示額の変更を反映してはならない（snapshot固定）。これが"
                            + "preflightForm23Compatibilityと実際のpopulateForm23書込みを、同一の"
                            + "@Transactionalスナップショットにできる根拠である。");

            // 比較対照: トランザクション外から読み直せば、コミット済みの新しい値が見える。
            Long seenAfterCommitOutsideTx = runInNewTransaction(
                    () -> budgetAllocationMapper.findOne(year, 3, category).getAllocatedAmount());
            assertEquals(concurrentAmount, seenAfterCommitOutsideTx,
                    "トランザクション外からは、コミット済みの新しい内示額が見えなければならない"
                            + "（上のsnapshot固定が分離レベルの違いを検出できる実効性を持つことの確認）");
        } finally {
            runInNewTransaction(() -> {
                BudgetAllocation reset = new BudgetAllocation();
                reset.setFiscalYear(year);
                reset.setBudgetTypeId(3);
                reset.setTargetCategory("少年女子");
                reset.setAllocatedAmount(0L);
                budgetAllocationMapper.upsert(reset);
                return null;
            });
        }
    }

    /**
     * NG-45是正（Take3、`docs/handoff/P4_Rollback/cycle_46_furusato_form23_take2.md`）:
     * 上記2テストは「Service呼出し前に別コミットした場合」と「mapperを直接用いた単一tx内の
     * REPEATABLE READ確認」に留まり、公開入口`buildAnnualPreview`/`exportAnnualClosingBook`自身の
     * 内部（検査直後・生成（2回目の読み取り）前）で、実際に別物理トランザクションがコミットした場合の
     * 実プロキシ・生成結果そのものは未実証だった、というDex(P4)差し戻しに対応する。
     * ExcelExportService#NG_45_TEST_HOOK（preflightForm23Compatibility()直後、populateForm23()が
     * 内示額を再読取する直前にのみ呼ばれるテスト専用フック、本番では常にno-op）を使い、sleepを使わず
     * CountDownLatchで実際のスレッド並行実行を決定的に同期する。分離レベルはMySQL既定の
     * REPEATABLE READ（アプリ側では変更していない）。
     */
    @Test
    void buildAnnualPreview_usesSameSnapshotForPreflightAndGeneration_evenWhenConcurrentCommitHappensBetween() throws Exception {
        int year = fiscalYear();
        Integer projectId = null;
        try {
            // 既知カテゴリ(区分1・成年男子)で様式2-3の訓練セクションに非例示行がある正常ケース。
            projectId = insertTrainingProject("成年男子", 3000);
            upsertAllocationAmount(year, 1, "成年男子", 10000L);

            List<Integer> ids = List.of(projectId);
            ExcelExportService.AnnualSubmissionInfo info = new ExcelExportService.AnnualSubmissionInfo();

            CountDownLatch hookReached = new CountDownLatch(1);
            CountDownLatch releaseHook = new CountDownLatch(1);
            ExcelExportService.NG_45_TEST_HOOK = () -> {
                hookReached.countDown();
                try {
                    releaseHook.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            };

            ExecutorService executor = Executors.newSingleThreadExecutor();
            try {
                Future<ExcelExportService.AnnualPreviewData> future =
                        executor.submit(() -> excelExportService.buildAnnualPreview(year, ids, info));

                assertTrue(hookReached.await(5, TimeUnit.SECONDS),
                        "preflightForm23Compatibility()直後のテストフックが呼ばれなければならない");

                // 別の独立した物理トランザクション（画面B相当）が、preflight直後・populateForm23の
                // 2回目の読み取り前に割り込んで、既知カテゴリの内示額を別の値へ変更する。
                runInNewTransaction(() -> {
                    upsertAllocationAmount(year, 1, "成年男子", 88888L);
                    return null;
                });

                releaseHook.countDown();
                ExcelExportService.AnnualPreviewData preview = future.get(10, TimeUnit.SECONDS);

                ExcelExportService.Form23Row row = preview.getForm23().getRows().stream()
                        .filter(r -> "成年男子".equals(r.getTargetCategory()) && "選手強化費".equals(r.getBudgetTypeLabel()))
                        .findFirst().orElseThrow(() -> new AssertionError("成年男子行が見つからない"));
                assertEquals(10000L, row.getAllocated(),
                        "buildAnnualPreview自身の呼び出し内（検査〜生成）は同一snapshotのはずであり、"
                                + "検査直後に別トランザクションがコミットした新しい内示額(88888)を反映してはならない");
            } finally {
                executor.shutdownNow();
                ExcelExportService.NG_45_TEST_HOOK = () -> { };
            }
        } finally {
            deleteProjectById(projectId);
            upsertAllocationAmount(year, 1, "成年男子", 0L);
        }
    }

    /** 上と同じ観点を、もう一方の公開入口exportAnnualClosingBook（実xlsx生成）で実証する。 */
    @Test
    void exportAnnualClosingBook_usesSameSnapshotForPreflightAndGeneration_evenWhenConcurrentCommitHappensBetween() throws Exception {
        int year = fiscalYear();
        Integer projectId = null;
        try {
            projectId = insertTrainingProject("少年男子", 4000);
            upsertAllocationAmount(year, 1, "少年男子", 20000L);

            List<Integer> ids = List.of(projectId);
            ExcelExportService.AnnualSubmissionInfo info = new ExcelExportService.AnnualSubmissionInfo();

            CountDownLatch hookReached = new CountDownLatch(1);
            CountDownLatch releaseHook = new CountDownLatch(1);
            ExcelExportService.NG_45_TEST_HOOK = () -> {
                hookReached.countDown();
                try {
                    releaseHook.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            };

            ExecutorService executor = Executors.newSingleThreadExecutor();
            byte[] xlsxBytes;
            try {
                Future<byte[]> future = executor.submit(() -> {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    excelExportService.exportAnnualClosingBook(year, ids, info, out);
                    return out.toByteArray();
                });

                assertTrue(hookReached.await(5, TimeUnit.SECONDS),
                        "preflightForm23Compatibility()直後のテストフックが呼ばれなければならない");

                runInNewTransaction(() -> {
                    upsertAllocationAmount(year, 1, "少年男子", 77777L);
                    return null;
                });

                releaseHook.countDown();
                xlsxBytes = future.get(10, TimeUnit.SECONDS);
            } finally {
                executor.shutdownNow();
                ExcelExportService.NG_45_TEST_HOOK = () -> { };
            }

            long allocatedInXlsx;
            try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(xlsxBytes))) {
                Sheet sheet = workbook.getSheet("様式２－３");
                allocatedInXlsx = -1;
                for (int r = 24; r <= 27; r++) { // 0-indexed 24〜27行（25〜28行目）
                    Row row = sheet.getRow(r);
                    if (row == null) continue;
                    Cell bCell = row.getCell(1);
                    if (bCell == null || bCell.getCellType() != org.apache.poi.ss.usermodel.CellType.STRING) continue;
                    if (!"少年男子".equals(bCell.getStringCellValue().replaceAll("[\\s　]", ""))) continue;
                    Cell kCell = row.getCell(10);
                    allocatedInXlsx = (kCell == null) ? 0 : (long) kCell.getNumericCellValue();
                    break;
                }
            }
            assertEquals(20000L, allocatedInXlsx,
                    "exportAnnualClosingBook自身の呼び出し内（検査〜生成）は同一snapshotのはずであり、"
                            + "実際に書き込まれたxlsxのK列(内示額)も、検査直後に別トランザクションがコミットした"
                            + "新しい内示額(77777)ではなく、検査時点の値(20000)のままでなければならない");
        } finally {
            deleteProjectById(projectId);
            upsertAllocationAmount(year, 1, "少年男子", 0L);
        }
    }

    private Integer insertTrainingProject(String category, int transportCost) {
        return runInNewTransaction(() -> {
            Project project = new Project();
            project.setName("強化練習");
            project.setBudgetTypeId(1);
            project.setTargetCategory(category);
            project.setEventDate(LocalDate.now());
            project.setLocationVenue("NG45検証会場_" + category);
            project.setLocationAccommodation("宿泊なし");
            projectMapper.insert(project);

            Member member = new Member();
            member.setName("NG45検証選手_" + category);
            member.setRole("選手");
            member.setAge(20);
            memberMapper.insert(member);

            ProjectParticipant participant = new ProjectParticipant();
            participant.setProjectId(project.getId());
            participant.setMemberId(member.getId());
            participantMapper.insert(participant);

            Expense expense = new Expense();
            expense.setProjectParticipantId(participant.getId());
            expense.setTransportMethod("自家用車");
            expense.setTransportRoute("宮崎-検証地");
            expense.setTransportDistanceKm(100);
            expense.setTransportCost(transportCost);
            expense.setAccommodationCost(0);
            expense.setMiscellaneousCost(0);
            expenseMapper.insert(expense);
            return project.getId();
        });
    }

    private void upsertAllocationAmount(int year, int budgetTypeId, String category, long amount) {
        runInNewTransaction(() -> {
            BudgetAllocation allocation = new BudgetAllocation();
            allocation.setFiscalYear(year);
            allocation.setBudgetTypeId(budgetTypeId);
            allocation.setTargetCategory(category);
            allocation.setAllocatedAmount(amount);
            budgetAllocationMapper.upsert(allocation);
            return null;
        });
    }

    private void deleteProjectById(Integer projectId) {
        if (projectId == null) return;
        runInNewTransaction(() -> {
            projectMapper.delete(projectId);
            return null;
        });
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
