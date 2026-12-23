package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseTollMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.ExpenseToll;
import com.miyazaki.icehockey.budgetsystem.model.Member;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cycle 46: 有料道路代（高速代）の保存時検証・旧データ安全停止・二重計上防止ロジックを検証する。
 * クラス全体に@Transactionalを付与し、各テスト終了時に自動ロールバックするため実DBは汚さない
 * （Cycle21SafetyAndTransactionTestと同じ前提）。
 */
@SpringBootTest
@Transactional
class Cycle46TollExpenseTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private ExpenseTollMapper expenseTollMapper;
    @Autowired private MemberMapper memberMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    /**
     * ロールバック失敗時の検証用。saveProjectData()の@Transactional(REQUIRED)は外側の
     * テストトランザクションに合流するため、例外発生直後に同一トランザクション内でSELECTすると
     * 「まだロールバックされていない途中経過（delete直後など）」が見えてしまう。
     * 独立した物理トランザクションで実行し、本当にロールバックされた状態を検証する
     * （Cycle21SafetyAndTransactionTestと同じ前提）。
     */
    private void runInNewTransactionExpectingRollback(Runnable action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.execute(status -> { action.run(); return null; });
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    @Test
    void newParticipant_withTolls_savesAsConfirmed() {
        int projectId = createProject();
        ProjectParticipant participant = newParticipant("Cycle46 新規太郎");
        Expense expense = newCarExpense(1000);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 500))));

        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(participant), List.of(expense), 18);

        ProjectParticipant saved = participantMapper.findByProjectId(projectId).get(0);
        Expense savedExpense = expenseMapper.findByProjectParticipantId(saved.getId()).get(0);
        assertEquals(Expense.TOLL_STATUS_CONFIRMED, savedExpense.getTollStatus());
        assertEquals(1, savedExpense.getTolls().size());
        assertEquals(500, savedExpense.getTolls().get(0).getAmount());
    }

    @Test
    void legacyUnconfirmedRow_addingTollWithoutConfirm_isRejectedAndRolledBack() {
        // セットアップ・検証・クリーンアップは、テストクラス外側の@Transactional(ロールバック専用)
        // ではなく、それぞれ独立した物理トランザクションでコミットする。同一トランザクション内では
        // deleteByProjectIdの効果がそのまま見えてしまい「本当にロールバックされたか」を正しく
        // 検証できないため（Cycle21SafetyAndTransactionTest.saveProject_existingProject_rollsBack...
        // と同じ前提）。このテストはコミットを伴うため、finallyで必ずprojectを削除して実DBを汚さない。
        String uniqueName = "Cycle46 旧データ太郎-" + System.nanoTime();
        int[] holder = new int[2];
        runInNewTransaction(() -> {
            int projectId = createProject();
            int participantId = createLegacyUnconfirmedParticipant(projectId, uniqueName, 2000);
            holder[0] = projectId;
            holder[1] = participantId;
            return null;
        });
        int projectId = holder[0];
        int participantId = holder[1];

        try {
            // TransactionTemplateのコールバック内で例外をキャッチせず外へ伝播させることで、
            // TransactionTemplateが正しくロールバックを発行する（内側で捕捉すると、rollback-only状態で
            // コミットしようとしてUnexpectedRollbackExceptionになる）。
            assertThrows(TollValidationException.class, () ->
                    runInNewTransactionExpectingRollback(() -> {
                        ProjectParticipant participant = existingParticipant(projectId, participantId);
                        Expense expense = newCarExpense(2000);
                        expense.setId(existingExpenseId(participantId));
                        expense.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 300))));
                        // tollConfirmedはfalseのまま(チェックなし)
                        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                                List.of(participant), List.of(expense), 18,
                                String.valueOf(participantId), null);
                    }));

            // 独立した新しい物理トランザクションで、本当にロールバックされた状態を検証する
            runInNewTransaction(() -> {
                ProjectParticipant after = participantMapper.findByProjectId(projectId).get(0);
                Expense afterExpense = expenseMapper.findByProjectParticipantId(after.getId()).get(0);
                assertEquals(2000, afterExpense.getTransportCost());
                assertEquals(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED, afterExpense.getTollStatus());
                assertTrue(afterExpense.getTolls().isEmpty());
                return null;
            });
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(projectId);
                return null;
            });
        }
    }

    @Test
    void legacyUnconfirmedRow_confirmedWithoutAddingTolls_transitionsToConfirmedWithNoTolls() {
        int projectId = createProject();
        int participantId = createLegacyUnconfirmedParticipant(projectId, "Cycle46 確認太郎", 1500);

        ProjectParticipant participant = existingParticipant(projectId, participantId);
        Expense expense = newCarExpense(1500);
        expense.setId(existingExpenseId(participantId));
        expense.setTollConfirmed(true); // トールは追加せず、確認のみ

        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(participant), List.of(expense), 18,
                String.valueOf(participantId), null);

        ProjectParticipant after = participantMapper.findByProjectId(projectId).get(0);
        Expense afterExpense = expenseMapper.findByProjectParticipantId(after.getId()).get(0);
        assertEquals(Expense.TOLL_STATUS_CONFIRMED, afterExpense.getTollStatus());
        assertNotNull(afterExpense.getTollConfirmedAt());
        assertTrue(afterExpense.getTolls().isEmpty());
    }

    @Test
    void legacyUnconfirmedRow_confirmedWithTolls_savesTollsAndConfirms() {
        int projectId = createProject();
        int participantId = createLegacyUnconfirmedParticipant(projectId, "Cycle46 確認太郎2", 1500);

        ProjectParticipant participant = existingParticipant(projectId, participantId);
        Expense expense = newCarExpense(1500);
        expense.setId(existingExpenseId(participantId));
        expense.setTollConfirmed(true);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 400))));

        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(participant), List.of(expense), 18,
                String.valueOf(participantId), null);

        ProjectParticipant after = participantMapper.findByProjectId(projectId).get(0);
        Expense afterExpense = expenseMapper.findByProjectParticipantId(after.getId()).get(0);
        assertEquals(Expense.TOLL_STATUS_CONFIRMED, afterExpense.getTollStatus());
        assertEquals(1, afterExpense.getTolls().size());
        assertEquals(400, afterExpense.getTolls().get(0).getAmount());
    }

    @Test
    void legacyUnconfirmedRow_editingOtherFieldsWithoutTollChange_staysUnconfirmed() {
        int projectId = createProject();
        int participantId = createLegacyUnconfirmedParticipant(projectId, "Cycle46 無変更太郎", 1800);

        ProjectParticipant participant = existingParticipant(projectId, participantId);
        Expense expense = newCarExpense(1800);
        expense.setId(existingExpenseId(participantId));
        // tollConfirmedなし、toll追加なし。他の項目(受領日)だけ変更するケースを模す
        expense.setReceiptDate(LocalDate.now());

        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(participant), List.of(expense), 18,
                String.valueOf(participantId), null);

        ProjectParticipant after = participantMapper.findByProjectId(projectId).get(0);
        Expense afterExpense = expenseMapper.findByProjectParticipantId(after.getId()).get(0);
        assertEquals(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED, afterExpense.getTollStatus(),
                "確認チェックを入れずに無変更保存しても、誤って確定扱いになってはならない");
    }

    @Test
    void nonCarTransport_withTolls_isRejected() {
        int projectId = createProject();
        ProjectParticipant participant = newParticipant("Cycle46 バス太郎");
        Expense expense = new Expense();
        expense.setTransportMethod("バス");
        expense.setTransportCost(1000);
        expense.setAccommodationCost(0);
        expense.setMiscellaneousCost(0);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 300))));

        assertThrows(TollValidationException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(participant), List.of(expense), 18));
    }

    @Test
    void amountPositive_withBlankRoute_isRejected() {
        int projectId = createProject();
        ProjectParticipant participant = newParticipant("Cycle46 区間未入力太郎");
        Expense expense = newCarExpense(1000);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "", 300))));

        assertThrows(TollValidationException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(participant), List.of(expense), 18));
    }

    @Test
    void amountOutOfRange_isRejected() {
        int projectId = createProject();
        ProjectParticipant participant = newParticipant("Cycle46 金額超過太郎");
        Expense expense = newCarExpense(1000);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 1_000_000))));

        assertThrows(TollValidationException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(participant), List.of(expense), 18));
    }

    @Test
    void blankRouteAndZeroAmount_isTreatedAsUnused_andNotSaved() {
        int projectId = createProject();
        ProjectParticipant participant = newParticipant("Cycle46 未使用太郎");
        Expense expense = newCarExpense(1000);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "", null))));

        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(participant), List.of(expense), 18);

        ProjectParticipant saved = participantMapper.findByProjectId(projectId).get(0);
        Expense savedExpense = expenseMapper.findByProjectParticipantId(saved.getId()).get(0);
        assertTrue(savedExpense.getTolls().isEmpty());
    }

    @Test
    void resave_recreatesTollsWithNewExpenseId_withoutLosingData() {
        // 全削除再作成パターンでも、送信された明細がそのまま新しいexpense idへ保存されることを確認する
        int projectId = createProject();
        ProjectParticipant participant = newParticipant("Cycle46 再保存太郎");
        Expense expense = newCarExpense(1000);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 500))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(participant), List.of(expense), 18);

        ProjectParticipant firstSaved = participantMapper.findByProjectId(projectId).get(0);
        Expense firstExpense = expenseMapper.findByProjectParticipantId(firstSaved.getId()).get(0);
        int firstExpenseId = firstExpense.getId();
        int firstTollId = firstExpense.getTolls().get(0).getId();

        // 2回目の保存(氏名を変えず再送信、交通費と高速代を追加変更)。
        // Dex(P4) Take5 NG-22是正: 旧tollを2件の新しいtollへ丸ごと差し替えるため、旧tollのIDを
        // deletedTollIdsへ明示的に申告する(申告しないと「説明のつかない欠落」として安全停止する)。
        ProjectParticipant participant2 = existingParticipant(projectId, firstSaved.getId());
        Expense expense2 = newCarExpense(1200);
        expense2.setId(firstExpenseId);
        expense2.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 600), toll("復路", "B～A", 600))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(participant2), List.of(expense2), 18,
                String.valueOf(firstSaved.getId()), null, String.valueOf(firstTollId));

        ProjectParticipant secondSaved = participantMapper.findByProjectId(projectId).get(0);
        Expense secondExpense = expenseMapper.findByProjectParticipantId(secondSaved.getId()).get(0);
        assertNotEquals(firstExpenseId, secondExpense.getId(),
                "全削除再作成パターンにより、expense idは毎回新規採番される");
        assertEquals(2, secondExpense.getTolls().size());
        assertEquals(1200L, secondExpense.getTollTotal());
    }

    @Test
    void routeFilled_withBlankAmount_isRejected() {
        // Dex(P4) NG-5: 区間が入力されているのに金額が未入力(null)の行を、無断で0円に変換しない。
        int projectId = createProject();
        ProjectParticipant participant = newParticipant("Cycle46 金額未入力太郎");
        Expense expense = newCarExpense(1000);
        expense.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", null))));

        assertThrows(TollValidationException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(participant), List.of(expense), 18));
    }

    @Test
    void staleParticipantId_notBelongingToThisProject_isRejectedAndRolledBack() {
        // Dex(P4) NG-2: 他活動のID・存在しないIDを送信した場合は、氏名が一致していても保存全体を拒否する。
        int projectId = createProject();
        createLegacyUnconfirmedParticipant(projectId, "Cycle46 ID改ざん太郎", 1000);

        int otherProjectId = createProject();
        int otherParticipantId = createLegacyUnconfirmedParticipant(otherProjectId, "Cycle46 別活動太郎", 1000);

        ProjectParticipant tampered = new ProjectParticipant();
        tampered.setId(otherParticipantId); // 他活動のparticipant.idを送信
        tampered.setMemberName("Cycle46 ID改ざん太郎");
        tampered.setMemberRole("選手");
        tampered.setIsAccommodated(false);
        Expense expense = newCarExpense(1000);

        try {
            assertThrows(StaleParticipantDataException.class, () ->
                    projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                            List.of(tampered), List.of(expense), 18));
        } finally {
            projectMapper.delete(otherProjectId);
        }
    }

    @Test
    void oldScreenWithoutAnyParticipantId_whenProjectAlreadyHasParticipants_isRejected() {
        // Dex(P4) NG-2: 既にDBに参加者がいる活動に対して、安定IDを一切送らない(旧画面)保存は拒否する。
        int projectId = createProject();
        createLegacyUnconfirmedParticipant(projectId, "Cycle46 旧画面太郎", 1000);

        ProjectParticipant noIdParticipant = newParticipant("Cycle46 旧画面太郎");
        Expense expense = newCarExpense(1000);

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(noIdParticipant), List.of(expense), 18));
    }

    @Test
    void duplicateParticipantIdInSameSubmission_isRejected() {
        // Dex(P4) NG-2: 同一の安定IDが複数行に使われている改ざんPOSTは保存全体を拒否する。
        int projectId = createProject();
        int participantId = createLegacyUnconfirmedParticipant(projectId, "Cycle46 重複ID太郎", 1000);

        ProjectParticipant p1 = existingParticipant(projectId, participantId);
        ProjectParticipant p2 = existingParticipant(projectId, participantId);
        Expense e1 = newCarExpense(1000);
        Expense e2 = newCarExpense(1000);

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(p1, p2), List.of(e1, e2), 18));
    }

    // ===== ヘルパー =====

    private int createProject() {
        Project p = new Project();
        p.setName("Cycle46テスト事業");
        p.setBudgetTypeId(1);
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.now());
        p.setLocationVenue("テスト会場");
        p.setLocationAccommodation("宿泊なし");
        projectMapper.insert(p);
        return p.getId();
    }

    private Project projectById(int id) {
        return projectMapper.findById(id);
    }

    private int createMember(String name) {
        Member m = new Member();
        m.setName(name);
        m.setRole("選手");
        memberMapper.insert(m);
        return m.getId();
    }

    private ProjectParticipant newParticipant(String memberName) {
        ProjectParticipant p = new ProjectParticipant();
        p.setMemberName(memberName);
        p.setMemberRole("選手");
        p.setIsAccommodated(false);
        return p;
    }

    private ProjectParticipant existingParticipant(int projectId, int participantId) {
        ProjectParticipant existing = participantMapper.findByProjectId(projectId).stream()
                .filter(p -> p.getId() == participantId).findFirst().orElseThrow();
        ProjectParticipant p = new ProjectParticipant();
        // Dex(P4) NG-2是正: 実画面と同じく安定ID(participant.id)を送り返す。idを送らないと
        // 「安定IDを一切送らない古い画面」とみなされStaleParticipantDataExceptionになる。
        p.setId(existing.getId());
        p.setMemberName(existing.getMemberName());
        p.setMemberRole(existing.getMemberRole());
        p.setIsAccommodated(false);
        return p;
    }

    /** Dex(P4) NG-18: 既存参加者を再送信する際、対応する既存経費のidを取得する(1参加者=1経費の前提)。 */
    private int existingExpenseId(int participantId) {
        return expenseMapper.findByProjectParticipantId(participantId).get(0).getId();
    }

    /** 自家用車・交通費指定・宿泊費/雑費0円のExpenseを作る */
    private Expense newCarExpense(int transportCost) {
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(transportCost);
        e.setAccommodationCost(0);
        e.setMiscellaneousCost(0);
        return e;
    }

    private ExpenseToll toll(String direction, String route, Integer amount) {
        ExpenseToll t = new ExpenseToll();
        t.setDirectionLabel(direction);
        t.setRouteLabel(route);
        t.setAmount(amount);
        return t;
    }

    /** 旧データ(toll_status=LEGACY_UNCONFIRMED)の参加者・経費を直接DBへ作る（マイグレーション直後を模す） */
    private int createLegacyUnconfirmedParticipant(int projectId, String memberName, int transportCost) {
        int memberId = createMember(memberName);
        ProjectParticipant p = new ProjectParticipant();
        p.setProjectId(projectId);
        p.setMemberId(memberId);
        p.setIsAccommodated(false);
        participantMapper.insert(p);

        Expense e = new Expense();
        e.setProjectParticipantId(p.getId());
        e.setTransportMethod("自家用車");
        e.setTransportCost(transportCost);
        e.setAccommodationCost(0);
        e.setMiscellaneousCost(0);
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        expenseMapper.insert(e);
        return p.getId();
    }
}
