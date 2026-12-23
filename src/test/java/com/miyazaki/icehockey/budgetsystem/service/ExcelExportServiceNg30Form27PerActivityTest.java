package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take6 NG-30是正、Take7 NG-34是正: Kazumax決定「様式2-7（事業別領収書２）を年度末だけでなく
 * 活動ごとの一式出力にも含める」の実装検証。exportAllFormsForProjects（/activity/export系の
 * 通常一式出力）が呼ぶbuildCombinedWorkbookへ2-7を追加したため、出力ブックに
 * 「2-7_」で始まるシートが活動数ぶん含まれ、既存の2-4/2-5/2-6は変わらず出力されることを確認する。
 * Dex指摘（Take7 NG-34）: 以前のgetLastRowNum()>=0だけの確認では、原本の内容が正しい・書込みなし・
 * 複数活動ごとに1枚・印刷範囲が維持されたことまでは証明しないため、原本テンプレート（書類.xlsx内の
 * SHEET_27）とセル単位で突き合わせ、印刷範囲(A1:J27)の一致、複数活動選択時の1枚ずつの生成を追加で検証する。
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
    void exportAllFormsForProjects_form27Sheet_isCellForCellIdenticalToTemplate_withCorrectPrintArea() throws Exception {
        int projectId = createProjectWithParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        excelExportService.exportAllFormsForProjects(List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()));
             InputStream templateIs = new ClassPathResource("書類.xlsx").getInputStream();
             Workbook templateWb = WorkbookFactory.create(templateIs)) {
            Sheet form27 = findSheetByPrefix(wb, "2-7_");
            assertNotNull(form27, "様式2-7シートが見つからない");
            Sheet templateForm27 = templateWb.getSheet("様式２－７　事業別領収書２");
            assertNotNull(templateForm27, "原本テンプレートに様式2-7シートが見つからない（テンプレート自体の構成が変わった可能性）");

            // Dex(P4) Take7 NG-34指摘: 「値は書き込まず空欄のまま複製する」方針を、行数の有無ではなく
            // 原本とセル単位で突き合わせて証明する。数式・文字列・数値いずれのセルも一切改変していない。
            assertEquals(templateForm27.getLastRowNum(), form27.getLastRowNum(),
                    "原本に対して行が増減している(populate相当の書込みが起きている疑い)");
            for (int r = 0; r <= templateForm27.getLastRowNum(); r++) {
                Row templateRow = templateForm27.getRow(r);
                Row actualRow = form27.getRow(r);
                if (templateRow == null) {
                    assertNull(actualRow, "原本に無い行が追加されている: row=" + r);
                    continue;
                }
                assertNotNull(actualRow, "原本にある行が欠落している: row=" + r);
                for (int c = 0; c <= templateRow.getLastCellNum(); c++) {
                    Cell templateCell = templateRow.getCell(c);
                    Cell actualCell = actualRow.getCell(c);
                    assertEquals(cellValueForCompare(templateCell), cellValueForCompare(actualCell),
                            "row=" + r + " col=" + c + " のセル内容が原本と異なる");
                }
            }

            // Dex(P4) Take7 NG-34指摘: 印刷範囲(applyPrintSettings/PrintForm.FORM_27で設定するA1:J27)が
            // 維持されていることを確認する（シート名引用の記法差異に依存しないよう範囲部分だけ照合）。
            String printArea = wb.getPrintArea(wb.getSheetIndex(form27));
            assertNotNull(printArea, "様式2-7の印刷範囲が設定されていない");
            assertTrue(printArea.contains("A1:J27") || printArea.contains("$A$1:$J$27"),
                    "様式2-7の印刷範囲がA1:J27から変わっている: " + printArea);
        }
    }

    @Test
    void exportAllFormsForProjects_multipleActivities_producesOneForm27SheetPerActivity() throws Exception {
        int projectId1 = createProjectWithParticipant();
        int projectId2 = createProjectWithParticipant();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        excelExportService.exportAllFormsForProjects(List.of(projectId1, projectId2), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            List<String> form27Names = new ArrayList<>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String name = wb.getSheetName(i);
                if (name.startsWith("2-7_")) form27Names.add(name);
            }
            assertEquals(2, form27Names.size(),
                    "選択した活動数(2件)ぶんの様式2-7シートが生成されるはず");
            assertNotEquals(form27Names.get(0), form27Names.get(1), "活動ごとのシート名は重複しないはず");
        }
    }

    private Sheet findSheetByPrefix(Workbook wb, String prefix) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            if (wb.getSheetName(i).startsWith(prefix)) return wb.getSheetAt(i);
        }
        return null;
    }

    private Object cellValueForCompare(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return null;
        switch (cell.getCellType()) {
            case STRING: return cell.getStringCellValue();
            case NUMERIC: return cell.getNumericCellValue();
            case BOOLEAN: return cell.getBooleanCellValue();
            case FORMULA: return cell.getCellFormula();
            default: return cell.toString();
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
