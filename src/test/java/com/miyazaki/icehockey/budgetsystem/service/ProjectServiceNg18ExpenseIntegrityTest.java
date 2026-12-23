package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take4 NG-18是正: 参加者ID集合の保護（NG-14/NG-11）だけでは、既存参加者に対応する経費行
 * (expenses[i]、1参加者=1経費行、hasMultipleExpensesガードで保証)がPOSTから欠落・差し替えられた
 * 場合を検出できない。以前はexpenses配列とparticipants配列の対応を検証せず、欠落時は黙って
 * new Expense()(空の経費)で埋めていたため、再作成(全削除→新規insert)で既存の交通費・宿泊費・
 * 有料道路代が消失し得た。既存参加者については、対応する経費idが削除前DB現在値の経費idと一致
 * することを要求する是正の検証。
 */
@SpringBootTest
@Transactional
class ProjectServiceNg18ExpenseIntegrityTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;

    @Test
    void existingParticipantWithMissingExpenseId_isRejected_insteadOfSilentlyWipingData() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG18 一郎");
        Expense original = newCarExpense(3000);
        original.setTolls(new java.util.ArrayList<>(List.of(toll("往路", "A～B", 500))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a), List.of(original), 18);

        ProjectParticipant saved = participantMapper.findByProjectId(projectId).get(0);
        int participantId = saved.getId();

        ProjectParticipant resubmitted = existingParticipant(projectId, participantId);
        // 既存の経費idを送らない(欠落・改ざん・フォームの不具合を模す)。交通費を0円に差し替えても
        // 送信してくるが、本来は別の理由で安全停止し、既存の3000円・有料道路代500円を消してはならない。
        Expense withoutId = newCarExpense(0);

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(resubmitted), List.of(withoutId), 18,
                        String.valueOf(participantId), null));

        Expense afterRejected = expenseMapper.findByProjectParticipantId(participantId).get(0);
        assertEquals(3000, afterRejected.getTransportCost(), "拒否された以上、既存の交通費は消えてはならない");
        assertEquals(1, afterRejected.getTolls().size(), "拒否された以上、既存の有料道路代明細は消えてはならない");
    }

    @Test
    void existingParticipantClaimingAnotherParticipantsExpenseId_isRejected() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG18 二郎");
        ProjectParticipant b = newParticipant("NG18 三郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a, b), List.of(newCarExpense(1000), newCarExpense(2000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int idA = saved.get(0).getId();
        int idB = saved.get(1).getId();
        int expenseIdOfB = expenseMapper.findByProjectParticipantId(idB).get(0).getId();

        ProjectParticipant resubmittedA = existingParticipant(projectId, idA);
        ProjectParticipant resubmittedB = existingParticipant(projectId, idB);
        Expense expenseForA = newCarExpense(1000);
        expenseForA.setId(expenseIdOfB); // 改ざん: Bの経費idをAの行で横取りしようとする
        Expense expenseForB = newCarExpense(2000);
        expenseForB.setId(expenseMapper.findByProjectParticipantId(idB).get(0).getId());

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(resubmittedA, resubmittedB), List.of(expenseForA, expenseForB), 18,
                        idA + "," + idB, null));
    }

    @Test
    void newParticipantClaimingExistingExpenseId_isRejected() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG18 四郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a), List.of(newCarExpense(1000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int existingParticipantId = saved.get(0).getId();
        int existingExpenseId = expenseMapper.findByProjectParticipantId(existingParticipantId).get(0).getId();

        ProjectParticipant newGuy = newParticipant("NG18 五郎"); // id未設定=新規参加者のつもり
        Expense hijack = newCarExpense(500);
        hijack.setId(existingExpenseId); // 新規のはずなのに既存の経費idを名乗る改ざん

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(newGuy), List.of(hijack), 18));
    }

    @Test
    void existingParticipantWithCorrectExpenseId_succeedsAndUpdatesData() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG18 六郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a), List.of(newCarExpense(1000)), 18);

        ProjectParticipant saved = participantMapper.findByProjectId(projectId).get(0);
        int participantId = saved.getId();
        int expenseId = expenseMapper.findByProjectParticipantId(participantId).get(0).getId();

        ProjectParticipant resubmitted = existingParticipant(projectId, participantId);
        Expense updated = newCarExpense(1500);
        updated.setId(expenseId);

        assertDoesNotThrow(() ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(resubmitted), List.of(updated), 18,
                        String.valueOf(participantId), null));

        ProjectParticipant after = participantMapper.findByProjectId(projectId).get(0);
        Expense afterExpense = expenseMapper.findByProjectParticipantId(after.getId()).get(0);
        assertEquals(1500, afterExpense.getTransportCost());
    }

    // ===== ヘルパー =====

    private int createProject() {
        Project p = new Project();
        p.setName("NG18テスト事業");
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
        p.setId(existing.getId());
        p.setMemberName(existing.getMemberName());
        p.setMemberRole(existing.getMemberRole());
        p.setIsAccommodated(false);
        return p;
    }

    private Expense newCarExpense(int transportCost) {
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(transportCost);
        e.setAccommodationCost(0);
        e.setMiscellaneousCost(0);
        return e;
    }

    private com.miyazaki.icehockey.budgetsystem.model.ExpenseToll toll(String direction, String route, Integer amount) {
        com.miyazaki.icehockey.budgetsystem.model.ExpenseToll t = new com.miyazaki.icehockey.budgetsystem.model.ExpenseToll();
        t.setDirectionLabel(direction);
        t.setRouteLabel(route);
        t.setAmount(amount);
        return t;
    }
}
