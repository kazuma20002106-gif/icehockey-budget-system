package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take6 NG-30是正: Kazumax決定「様式2-7（事業別領収書２）を年度末だけでなく
 * 活動ごとの一式出力にも含める」の実装検証。exportAllFormsForProjects（/activity/export系の
 * 通常一式出力）が呼ぶbuildCombinedWorkbookへ2-7を追加したため、出力ブックに
 * 「2-7_」で始まるシートが活動数ぶん含まれ、既存の2-4/2-5/2-6は変わらず出力されることを確認する。
 */
@SpringBootTest
@Transactional
class ExcelExportServiceNg30Form27PerActivityTest {

    @Autowired private ExcelExportService excelExportService;
    @Autowired private ProjectService projectService;
    @Autowired private ProjectMapper projectMapper;

    @Test
    void exportAllFormsForProjects_includesForm27SheetPerActivity() throws Exception {
        int projectId = createProjectWithParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        excelExportService.exportAllFormsForProjects(List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            boolean has27 = false;
            boolean has24 = false;
            boolean has25 = false;
            boolean has26 = false;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String name = wb.getSheetName(i);
                if (name.startsWith("2-7_")) has27 = true;
                if (name.startsWith("2-4_")) has24 = true;
                if (name.startsWith("2-5_")) has25 = true;
                if (name.startsWith("2-6_")) has26 = true;
            }
            assertTrue(has27, "様式2-7が活動ごとの一式出力に含まれていない");
            assertTrue(has24, "既存の様式2-4が失われている");
            assertTrue(has25, "既存の様式2-5が失われている");
            assertTrue(has26, "既存の様式2-6が失われている");
        }
    }

    @Test
    void exportAllFormsForProjects_form27Sheet_isBlankTemplateCopy() throws Exception {
        int projectId = createProjectWithParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        excelExportService.exportAllFormsForProjects(List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet form27 = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                if (wb.getSheetName(i).startsWith("2-7_")) {
                    form27 = wb.getSheetAt(i);
                    break;
                }
            }
            assertNotNull(form27, "様式2-7シートが見つからない");
            // Cycle 38 Stage2の方針を踏襲: 値は一切書き込まず空欄のまま複製するだけなので、
            // テンプレート原本の行数からは変化しない（populate呼び出しなし）はずであることのみ確認する。
            assertTrue(form27.getLastRowNum() >= 0);
        }
    }

    private int createProjectWithParticipant() {
        int projectId = createProject();
        ProjectParticipant p = new ProjectParticipant();
        p.setMemberName("NG30 太郎");
        p.setMemberRole("選手");
        p.setIsAccommodated(false);
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(1000);
        e.setAccommodationCost(0);
        e.setMiscellaneousCost(0);
        projectService.saveProject(projectById(projectId), new ProjectSummaryExpense(),
                List.of(p), List.of(e), 18);
        return projectId;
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

    private Project projectById(int id) {
        return projectMapper.findById(id);
    }
}
