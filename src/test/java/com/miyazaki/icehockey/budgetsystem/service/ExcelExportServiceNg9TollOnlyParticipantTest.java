package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.ExpenseToll;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) NG-9是正: 交通費・宿泊費・個人雑費がすべて0円で、有料道路代だけが1円以上あり
 * CONFIRMED済みの参加者（＝正しく保存された「高速代のみ」の利用者）が、hasAnyCost()基準の
 * ために様式2-6の対象選定から黙って除外されないことを検証する。
 * 「0円で記載」「記載しない」のどちらかを無断で決めず、この参加者が1人でも含まれる場合は
 * 様式2-6を含む出力自体を安全停止しなければならない。
 * クラス全体に@Transactionalを付与し、各テスト終了時に自動ロールバックする（既存Cycle46テストと同じ前提）。
 */
@SpringBootTest
@Transactional
class ExcelExportServiceNg9TollOnlyParticipantTest {

    @Autowired private ExcelExportService excelExportService;
    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;

    @Test
    void preflightTollOnlyParticipants_detectsConfirmedTollOnlyParticipant() {
        int projectId = createProjectWithTollOnlyParticipant();

        assertThrows(ExcelExportService.TollOnlyParticipantException.class,
                () -> excelExportService.preflightTollOnlyParticipants(List.of(projectId)));
    }

    @Test
    void exportForm26_stopsBeforeWritingAnyBytes_whenTollOnlyParticipantExists() throws Exception {
        int projectId = createProjectWithTollOnlyParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertThrows(ExcelExportService.TollOnlyParticipantException.class,
                () -> excelExportService.exportForm26(List.of(projectId), out));
        // 安全停止した以上、ワークブックの書き込みは一切行われていない（出力バイト数0）。
        assertEquals(0, out.size());
    }

    @Test
    void exportAllFormsForProjects_alsoStops_becauseItIncludesForm26() throws Exception {
        int projectId = createProjectWithTollOnlyParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertThrows(ExcelExportService.TollOnlyParticipantException.class,
                () -> excelExportService.exportAllFormsForProjects(List.of(projectId), out));
        assertEquals(0, out.size());
    }

    @Test
    void exportForm25_isNotAffected_becauseItHasNoAmounts() throws Exception {
        int projectId = createProjectWithTollOnlyParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        // 様式2-5は名簿のみで金額を含まないため、高速代のみの参加者がいても出力できる。
        assertDoesNotThrow(() -> excelExportService.exportForm25(List.of(projectId), out));
        assertTrue(out.size() > 0);
    }

    @Test
    void exportForm24_isNotAffected_becauseItAlreadyCombinesTransportAndToll() throws Exception {
        int projectId = createProjectWithTollOnlyParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        // 様式2-4は交通費内訳へ燃料代＋有料道路代を1回だけ合算して書き込むため、
        // 高速代のみの参加者でも黙って除外される欠陥は発生しない（過剰停止しない）。
        assertDoesNotThrow(() -> excelExportService.exportForm24(List.of(projectId), out));
        assertTrue(out.size() > 0);
    }

    @Test
    void preflightTollOnlyParticipants_detectsEvenWhenAccommodationCostIsPositive() {
        // Dex(P4) NG-16: 宿泊費が1円以上あれば hasAnyCost()==true になるため、以前の判定条件
        // (!hasAnyCost(part) && toll>0) はこのケースを見逃していた（Dex指摘: 「宿泊の有無で
        // 許可された根拠はない」）。交通費0円・有料道路代>0だけで判定する是正後は、宿泊費の
        // 値を問わず検出できなければならない。
        int projectId = createProject();
        ProjectParticipant p = newParticipant("NG16 宿泊あり高速代太郎");
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(0);
        e.setAccommodationCost(5000);
        e.setMiscellaneousCost(0);
        e.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 700))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(p), List.of(e), 18);

        assertThrows(ExcelExportService.TollOnlyParticipantException.class,
                () -> excelExportService.preflightTollOnlyParticipants(List.of(projectId)));
    }

    @Test
    void ordinaryParticipantWithFuelCost_doesNotTriggerTollOnlyCheck() {
        int projectId = createProject();
        ProjectParticipant p = newParticipant("NG9 通常太郎");
        Expense e = newCarExpense(1000);
        e.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 500))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(p), List.of(e), 18);

        assertDoesNotThrow(() -> excelExportService.preflightTollOnlyParticipants(List.of(projectId)));
    }

    // ===== ヘルパー =====

    /** 燃料代・宿泊費・個人雑費すべて0円で、有料道路代だけ1円以上ありCONFIRMED保存された参加者を1名持つ活動を作る */
    private int createProjectWithTollOnlyParticipant() {
        int projectId = createProject();
        ProjectParticipant p = newParticipant("NG9 高速代のみ太郎");
        Expense e = newCarExpense(0);
        e.setTolls(new ArrayList<>(List.of(toll("往路", "A～B", 700))));
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(p), List.of(e), 18);
        return projectId;
    }

    private int createProject() {
        Project p = new Project();
        // 様式2-4のpreflightOfficialProjectNamesに通す必要があるため正式事業名を使う。
        p.setName("強化練習");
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
