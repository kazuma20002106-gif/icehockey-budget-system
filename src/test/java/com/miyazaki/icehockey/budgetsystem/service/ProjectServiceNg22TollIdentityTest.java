package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.ExpenseToll;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take5 NG-22是正: 経費ID一致検査（NG-18）だけでは、既存expenseに紐づく有料道路代明細
 * (expense_tolls)のうち一部が送信から単に欠落した場合（利用者の明示操作ではない、送信漏れ・
 * JSバグ・改ざん等）を検出できない。各既存expenseのtoll ID集合＝「送信された既存toll行」∪
 * 「明示削除されたtoll ID(deletedTollIds)」に過不足なく一致することを要求する是正の検証。
 */
@SpringBootTest
@Transactional
class ProjectServiceNg22TollIdentityTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;

    @Test
    void droppingOneOfTwoTollsWithoutDeclaringDeletion_isRejected_dataUnchanged() {
        int projectId = createProject();
        ProjectParticipant p = newParticipant("NG22 一郎");
        Expense original = newCarExpense(1000);
        original.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 300), toll("復路", "B～A", 300))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(), List.of(p), List.of(original), 18);

        ProjectParticipant saved = participantMapper.findByProjectId(projectId).get(0);
        Expense savedExpense = expenseMapper.findByProjectParticipantId(saved.getId()).get(0);
        int expenseId = savedExpense.getId();
        List<ExpenseToll> oldTolls = savedExpense.getTolls();
        assertEquals(2, oldTolls.size());

        // 送信にtoll1件だけを含め、もう1件の削除を申告しない(送信漏れ・JSバグ等を模す)。
        ProjectParticipant resubmitted = existingParticipant(projectId, saved.getId());
        Expense resubmittedExpense = newCarExpense(1000);
        resubmittedExpense.setId(expenseId);
        ExpenseToll keep = toll("往路", "A～B", 300);
        keep.setId(oldTolls.get(0).getId());
        resubmittedExpense.setTolls(new ArrayList<>(List.of(keep)));

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(resubmitted), List.of(resubmittedExpense), 18,
                        String.valueOf(saved.getId()), null, null));

        Expense afterRejected = expenseMapper.findByProjectParticipantId(saved.getId()).get(0);
        assertEquals(2, afterRejected.getTolls().size(), "拒否された以上、既存のtoll明細は消えてはならない");
    }

    @Test
    void droppingOneTollWithExplicitDeletion_succeeds() {
        int projectId = createProject();
        ProjectParticipant p = newParticipant("NG22 二郎");
        Expense original = newCarExpense(1000);
        original.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 300), toll("復路", "B～A", 300))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(), List.of(p), List.of(original), 18);

        ProjectParticipant saved = participantMapper.findByProjectId(projectId).get(0);
        Expense savedExpense = expenseMapper.findByProjectParticipantId(saved.getId()).get(0);
        int expenseId = savedExpense.getId();
        List<ExpenseToll> oldTolls = savedExpense.getTolls();
        int keepTollId = oldTolls.get(0).getId();
        int removeTollId = oldTolls.get(1).getId();

        ProjectParticipant resubmitted = existingParticipant(projectId, saved.getId());
        Expense resubmittedExpense = newCarExpense(1000);
        resubmittedExpense.setId(expenseId);
        ExpenseToll keep = toll("往路", "A～B", 300);
        keep.setId(keepTollId);
        resubmittedExpense.setTolls(new ArrayList<>(List.of(keep)));

        assertDoesNotThrow(() ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(resubmitted), List.of(resubmittedExpense), 18,
                        String.valueOf(saved.getId()), null, String.valueOf(removeTollId)));

        // saveProjectDataは全削除→新規insertのため、参加者は新しいIDで再作成される
        ProjectParticipant afterParticipant = participantMapper.findByProjectId(projectId).get(0);
        Expense after = expenseMapper.findByProjectParticipantId(afterParticipant.getId()).get(0);
        assertEquals(1, after.getTolls().size());
        assertEquals(300, after.getTolls().get(0).getAmount());
    }

    @Test
    void addingNewTollAlongsideExistingOne_succeeds() {
        int projectId = createProject();
        ProjectParticipant p = newParticipant("NG22 三郎");
        Expense original = newCarExpense(1000);
        original.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 300))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(), List.of(p), List.of(original), 18);

        ProjectParticipant saved = participantMapper.findByProjectId(projectId).get(0);
        Expense savedExpense = expenseMapper.findByProjectParticipantId(saved.getId()).get(0);
        int expenseId = savedExpense.getId();
        int existingTollId = savedExpense.getTolls().get(0).getId();

        ProjectParticipant resubmitted = existingParticipant(projectId, saved.getId());
        Expense resubmittedExpense = newCarExpense(1000);
        resubmittedExpense.setId(expenseId);
        ExpenseToll keep = toll("往路", "A～B", 300);
        keep.setId(existingTollId);
        ExpenseToll added = toll("復路", "B～A", 400); // 新規行、idは未設定のまま

        resubmittedExpense.setTolls(new ArrayList<>(List.of(keep, added)));

        assertDoesNotThrow(() ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(resubmitted), List.of(resubmittedExpense), 18,
                        String.valueOf(saved.getId()), null, null));

        ProjectParticipant afterParticipant = participantMapper.findByProjectId(projectId).get(0);
        Expense after = expenseMapper.findByProjectParticipantId(afterParticipant.getId()).get(0);
        assertEquals(2, after.getTolls().size());
    }

    @Test
    void claimingAnotherExpensesTollId_isRejected() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG22 四郎");
        ProjectParticipant b = newParticipant("NG22 五郎");
        Expense ea = newCarExpense(1000);
        ea.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 300))));
        Expense eb = newCarExpense(1000);
        eb.setTolls(new ArrayList<>(List.of(toll("往路", "C～D", 400))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(), List.of(a, b), List.of(ea, eb), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int idA = saved.get(0).getId();
        int idB = saved.get(1).getId();
        int expenseIdA = expenseMapper.findByProjectParticipantId(idA).get(0).getId();
        int expenseIdB = expenseMapper.findByProjectParticipantId(idB).get(0).getId();
        int tollIdOfB = expenseMapper.findByProjectParticipantId(idB).get(0).getTolls().get(0).getId();

        ProjectParticipant resubmittedA = existingParticipant(projectId, idA);
        ProjectParticipant resubmittedB = existingParticipant(projectId, idB);
        Expense resubmittedExpenseA = newCarExpense(1000);
        resubmittedExpenseA.setId(expenseIdA);
        ExpenseToll hijack = toll("往路", "A～B", 300);
        hijack.setId(tollIdOfB); // 改ざん: Bのtoll idをAの行で横取りしようとする
        resubmittedExpenseA.setTolls(new ArrayList<>(List.of(hijack)));
        Expense resubmittedExpenseB = newCarExpense(1000);
        resubmittedExpenseB.setId(expenseIdB);
        ExpenseToll keepB = toll("往路", "C～D", 400);
        keepB.setId(tollIdOfB);
        resubmittedExpenseB.setTolls(new ArrayList<>(List.of(keepB)));

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(resubmittedA, resubmittedB), List.of(resubmittedExpenseA, resubmittedExpenseB), 18,
                        idA + "," + idB, null, null));
    }

    // ===== ヘルパー =====

    private int createProject() {
        Project p = new Project();
        p.setName("NG22テスト事業");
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

    private ExpenseToll toll(String direction, String route, Integer amount) {
        ExpenseToll t = new ExpenseToll();
        t.setDirectionLabel(direction);
        t.setRouteLabel(route);
        t.setAmount(amount);
        return t;
    }
}
