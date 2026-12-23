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
 * Dex(P4) NG-11/NG-14是正: 2名以上の参加者がいる活動で、1名だけ参加者IDが送信から欠けた場合に、
 * 「利用者が画面で明示的に削除した」のか「他操作との競合・送信の欠落」なのかを区別できることを
 * 検証する。
 * NG-14是正前は、baselineParticipantIdsCsv(フォームを開いた時点のID一覧)と現在のDB状態が一致して
 * さえいれば、送信に含まれないIDを無条件に「明示削除」と見なしていた。しかしこれは「利用者が
 * 明示的に削除した場合」と「何らかの理由で送信が欠落した場合」のどちらでも同一のPOST形状になり、
 * 区別できない（Dex P4 Take3 NG-14の指摘どおり、以前のP3報告「区別できる」は成立しない）。
 * 是正後は、baselineとは別経路のdeletedParticipantIdsCsv(removeRow()が追記する明示削除の証拠)を
 * 必須とし、「現在のDB行集合＝送信された既存行∪明示削除リスト」の一致を検証する。baselineが
 * 渡されない既存活動の保存は、弱い検査へ後退せず安全停止する。
 * クラス全体に@Transactionalを付与し、各テスト終了時に自動ロールバックする（既存Cycle46テストと同じ前提）。
 */
@SpringBootTest
@Transactional
class ProjectServiceNg11ParticipantSafetyTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;

    @Test
    void baselineMatchesSubmissionAndDeletedIdDeclared_removingOneOfTwo_succeeds() {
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
        Expense keepExpense = newCarExpense(1000);
        keepExpense.setId(existingExpenseId(keepId)); // Dex(P4) NG-18: 既存経費idを送り返す
        // 利用者が画面でNG11次郎の行を削除した(removeRow)ことを模す: 送信にkeepIdの1行だけ含め、
        // removeIdをdeletedParticipantIdsへ明示的に申告する。
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(keep), List.of(keepExpense), 18, baseline, String.valueOf(removeId));

        // Recreate参照(saveProjectDataは毎回全削除→新IDで再作成するため、keepIdは生き残らない。
        // 「残った1名が消したつもりのない次郎ではなく太郎である」ことを氏名で確認する。
        List<ProjectParticipant> after = participantMapper.findByProjectId(projectId);
        assertEquals(1, after.size());
        assertEquals("NG11 太郎", after.get(0).getMemberName());
    }

    @Test
    void baselineMatchesSubmissionButNoDeletedIdDeclared_removingOneOfTwo_isRejectedAsStale() {
        // Dex(P4) NG-14の核心: baselineと現在DBが一致していても、deletedParticipantIdsで
        // 明示的に申告されていないIDの欠落は「利用者の明示削除」と「送信の不正な欠落」を区別
        // できないため、無条件に通してはならない。
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG14 一郎");
        ProjectParticipant b = newParticipant("NG14 二郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a, b), List.of(newCarExpense(1000), newCarExpense(2000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int keepId = saved.get(0).getId();
        int droppedId = saved.get(1).getId();
        String baseline = keepId + "," + droppedId;

        ProjectParticipant keep = existingParticipant(projectId, keepId);
        // deletedParticipantIdsを渡さない(null)まま、droppedIdの行だけが送信から消える。
        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(keep), List.of(newCarExpense(1000)), 18, baseline, null));

        List<ProjectParticipant> afterRejected = participantMapper.findByProjectId(projectId);
        assertEquals(2, afterRejected.size());
    }

    @Test
    void deletedIdNotInBaseline_isRejectedAsTamperedOrInvalid() {
        // deletedParticipantIdsに、そもそもbaseline（フォームを開いた時点のID集合）に存在しない
        // IDが申告された場合は改ざん・不整合とみなし拒否する。
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG14 三郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a), List.of(newCarExpense(1000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int keepId = saved.get(0).getId();
        String baseline = String.valueOf(keepId);
        String bogusDeletedId = String.valueOf(keepId + 999999);

        ProjectParticipant keep = existingParticipant(projectId, keepId);
        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(keep), List.of(newCarExpense(1000)), 18, baseline, bogusDeletedId));

        List<ProjectParticipant> after = participantMapper.findByProjectId(projectId);
        assertEquals(1, after.size());
    }

    @Test
    void deletedIdAlsoSubmitted_isRejectedAsContradictory() {
        // 同じIDが「送信された既存行」と「明示削除リスト」の両方に現れるのは、改ざんまたは
        // クライアント側の不整合を示すため拒否する。
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG14 四郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a), List.of(newCarExpense(1000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int keepId = saved.get(0).getId();
        String baseline = String.valueOf(keepId);

        ProjectParticipant keep = existingParticipant(projectId, keepId);
        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(keep), List.of(newCarExpense(1000)), 18, baseline, String.valueOf(keepId)));

        List<ProjectParticipant> after = participantMapper.findByProjectId(projectId);
        assertEquals(1, after.size());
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
                        List.of(keep), List.of(newCarExpense(1000)), 18, staleBaseline, null));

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
                        List.of(keep), List.of(newCarExpense(1000)), 18, baselineWithGhost, null));
    }

    @Test
    void existingActivityWithoutBaseline_isRejectedAsUnsafe_insteadOfFallingBackToWeakCheck() {
        // Dex(P4) NG-14: missing/invalid基準・削除情報のない旧Service呼び出し・直接POSTは、
        // 既存活動（DBに参加者が1人以上いる）では弱い検査（1件でも実在IDがあれば通す）へ
        // 後退させず、安全停止する。新規活動（DBに参加者がまだいない）は保護対象がないため
        // この強い検査の対象外（createProjectヘルパー自体がこの経路で正しく動くことで別途確認済み）。
        int projectId = createProject();
        ProjectParticipant a = newParticipant("NG14 五郎");
        ProjectParticipant b = newParticipant("NG14 六郎");
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(a, b), List.of(newCarExpense(1000), newCarExpense(2000)), 18);

        List<ProjectParticipant> saved = participantMapper.findByProjectId(projectId);
        int keepId = saved.get(0).getId();
        ProjectParticipant keep = existingParticipant(projectId, keepId);

        assertThrows(StaleParticipantDataException.class, () ->
                projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                        List.of(keep), List.of(newCarExpense(1000)), 18));

        List<ProjectParticipant> afterRejected = participantMapper.findByProjectId(projectId);
        assertEquals(2, afterRejected.size());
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

    /** Dex(P4) NG-18: 既存参加者を再送信する際、対応する既存経費のidを取得する(1参加者=1経費の前提)。 */
    private int existingExpenseId(int participantId) {
        return expenseMapper.findByProjectParticipantId(participantId).get(0).getId();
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
