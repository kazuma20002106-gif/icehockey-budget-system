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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) NG-11是正: 2名以上の参加者がいる活動で、1名だけ参加者IDが送信から欠けた場合に、
 * 「利用者が画面で明示的に削除した」のか「他操作との競合・送信の欠落」なのかを区別できることを
 * 検証する。baselineParticipantIdsCsv(活動入力フォームのhidden input由来)を渡した場合だけ、
 * この強い検査が有効になる（レガシー呼び出しは従来どおり）。
 * クラス全体に@Transactionalを付与し、各テスト終了時に自動ロールバックする（既存Cycle46テストと同じ前提）。
 */
@SpringBootTest
@Transactional
class ProjectServiceNg11ParticipantSafetyTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectParticipantMapper participantMapper;

    @Test
    void baselineMatchesSubmission_removingOneOfTwo_isTreatedAsExplicitDeletion() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG11 太郎");
        ProjectParticipant b = newParticipant("NG11 次郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a, b), List.of(newCarExpense(1000), newCarExpense(2000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        assertEquals(2, saved.size());
        int keepId = saved.get(0).getId();
        int removeId = saved.get(1).getId();
        String baseline = keepId + "," + removeId;

        ProjectParticipant keep = existingParticipant(projectId, keepId);
        // 利用者が画面でNG11次郎の行を削除した(removeRow)ことを模す: 送信にkeepIdの1行だけ含める。
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(keep), List.of(newCarExpense(1000)), 18, baseline);

        // Recreate参照(saveProjectDataは毎回全削除→新IDで再作成するため、keepIdは生き残らない。
        // 「残った1名が消したつもりのない次郎ではなく太郎である」ことを氏名で確認する。
        List<ProjectParticipant> after = participantMapper.findByProjectId(projectId);
        assertEquals(1, after.size());
        assertEquals("NG11 太郎", after.get(0).getMemberName());
    }

    @Test
    void baselineMissingDroppedParticipant_isRejectedAsStale_insteadOfSilentlyDeletingBoth() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG11 花子");
        ProjectParticipant b = newParticipant("NG11 三郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a, b), List.of(newCarExpense(1000), newCarExpense(2000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int keepId = saved.get(0).getId();
        int droppedId = saved.get(1).getId();
        // baselineが「フォームを開いた時点」より古い(droppedIdを含まない)状態を模す。
        // これはdroppedIdの行が利用者の明示操作ではなく、何らかの理由で最初から送信対象外に
        // なっていたことを意味するため、黙って1名だけ残す保存をせず拒否しなければならない。
        String staleBaseline = String.valueOf(keepId);

        ProjectParticipant keep = existingParticipant(projectId, keepId);
        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(keep), List.of(newCarExpense(1000)), 18, staleBaseline));

        // 拒否された以上、DB上の2名はどちらも消えずに残っていなければならない。
        List<ProjectParticipant> afterRejected = participantMapper.findByProjectId(projectId);
        assertEquals(2, afterRejected.size());
    }

    @Test
    void baselineWithExtraUnknownId_isRejectedAsStale() {
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG11 四郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a), List.of(newCarExpense(1000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int keepId = saved.get(0).getId();
        // baselineに、実在しないID(他操作で既に削除された等)が混ざっているケース。
        String baselineWithGhost = keepId + "," + (keepId + 999999);

        ProjectParticipant keep = existingParticipant(projectId, keepId);
        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(keep), List.of(newCarExpense(1000)), 18, baselineWithGhost));
    }

    @Test
    void legacyCallWithoutBaseline_keepsPreviousWeakCheckBehavior() {
        // baselineParticipantIdsCsvを渡さない(null)従来呼び出しは、これまでどおり動作を変えない
        // （直接Service呼び出しの既存テスト・レガシー経路の後方互換）。
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG11 五郎");
        ProjectParticipant b = newParticipant("NG11 六郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a, b), List.of(newCarExpense(1000), newCarExpense(2000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int keepId = saved.get(0).getId();
        ProjectParticipant keep = existingParticipant(projectId, keepId);

        // baseline不在のためNG-11の強い検査は働かないが、例外にはならず従来どおり保存できる。
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(keep), List.of(newCarExpense(1000)), 18);

        List<ProjectParticipant> after = participantMapper.findByProjectId(projectId);
        assertEquals(1, after.size());
    }

    // ===== ヘルパー（Cycle46TollExpenseTestと同じ作法） =====

    private int createProject() {
        Project p = new Project();
        p.setName("NG11テスト事業");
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
}
