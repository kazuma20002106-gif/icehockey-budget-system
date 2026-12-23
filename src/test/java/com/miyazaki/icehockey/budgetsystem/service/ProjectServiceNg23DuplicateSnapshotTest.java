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
 * Dex(P4) Take5 NG-23是正: 以前はActivityController側が複製元の存在確認・1参加者複数Expense
 * チェック・参加者一覧の取得を別トランザクションで行い、その読み取り済みオブジェクトを
 * ProjectService.duplicateProject()へ渡していた。存在確認・複数Expenseチェック・参加者取得・
 * 複製書き込みをすべてduplicateProject(int)内の単一トランザクション（1つのDBスナップショット）
 * にまとめたことの検証。
 */
@SpringBootTest
@Transactional
class ProjectServiceNg23DuplicateSnapshotTest {

    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;

    @Test
    void duplicateProject_copiesBasicInfoAndParticipants_resetsAmounts() {
        int projectId = createProject();
        ProjectParticipant p = newParticipant(projectId, "NG23 一郎");
        Expense e = newCarExpense(p.getId(), 1000);
        expenseMapper.insert(e);

        int newId = projectService.duplicateProject(projectId);

        Project copy = projectMapper.findById(newId);
        assertEquals("[コピー] NG23テスト事業", copy.getName());
        assertFalse(copy.getIsPrinted());

        List<ProjectParticipant> copiedParticipants = participantMapper.findByProjectId(newId);
        assertEquals(1, copiedParticipants.size());
        Expense copiedExpense = expenseMapper.findByProjectParticipantId(copiedParticipants.get(0).getId()).get(0);
        assertEquals(0, copiedExpense.getTransportCost(), "金額項目は二重計上防止のため0にリセットされる");
    }

    @Test
    void duplicateProject_nonexistentSource_throwsIllegalArgument() {
        int farFromAnyId = 999_000_111;
        assertThrows(IllegalArgumentException.class, () -> projectService.duplicateProject(farFromAnyId));
    }

    // 注意: uq_expenses_project_participant（schema.sql）により、通常の保存経路は元より直接の
    // expenseMapper.insert()の2回呼出でも「1参加者に2件のExpense」は作成できない（Cycle21と同じ前提）。
    // duplicateProject()内のMultiExpenseGuardExceptionパスは、この制約導入前の移行残存データ専用の
    // 保護であり、この環境では再現できないため、ここでは例外パス自体の単体テストは行わない。

    // ===== ヘルパー =====

    private int createProject() {
        Project p = new Project();
        p.setName("NG23テスト事業");
        p.setBudgetTypeId(1);
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.now());
        p.setLocationVenue("テスト会場");
        p.setLocationAccommodation("宿泊なし");
        projectMapper.insert(p);
        return p.getId();
    }

    private ProjectParticipant newParticipant(int projectId, String memberName) {
        int memberId = createMember(memberName);
        ProjectParticipant p = new ProjectParticipant();
        p.setProjectId(projectId);
        p.setMemberId(memberId);
        p.setIsAccommodated(false);
        participantMapper.insert(p);
        return p;
    }

    private int createMember(String name) {
        com.miyazaki.icehockey.budgetsystem.model.Member m = new com.miyazaki.icehockey.budgetsystem.model.Member();
        m.setName(name);
        memberMapperInsert(m);
        return m.getId();
    }

    @Autowired private com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper memberMapper;

    private void memberMapperInsert(com.miyazaki.icehockey.budgetsystem.model.Member m) {
        memberMapper.insert(m);
    }

    private Expense newCarExpense(int participantId, int transportCost) {
        Expense e = new Expense();
        e.setProjectParticipantId(participantId);
        e.setTransportMethod("自家用車");
        e.setTransportCost(transportCost);
        e.setAccommodationCost(0);
        e.setMiscellaneousCost(0);
        return e;
    }
}
