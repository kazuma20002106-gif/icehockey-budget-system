package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTDrawing;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cycle 41: 選手強化費様式2-4 原本一致是正のDocker実出力検証(E2E)。
 * P2指示(§4.3): 既存データへの保存POSTは行わず、クラス全体の@TransactionalによりProjectService.saveProject()
 * 実呼び出し→実際にExcelExportServiceで生成した出力ブックを検査した後、テスト終了時に自動ロールバックする
 * （Cycle21SafetyAndTransactionTest・ExcelExportServiceCycle39Testと同じ隔離方針。Kazumaxの本物DBへは
 * 一切コミットされない）。テンプレート単体のみを見るExcelExportServiceTestの新規テストとは異なり、
 * 実際の生成パイプライン(exportForm24)を通した出力ブックそのものを検証する。
 */
@SpringBootTest
@Transactional
class ExcelExportServiceCycle41Test {

    @Autowired
    private ExcelExportService excelExportService;
    @Autowired
    private ProjectService projectService;

    private static final String FORM24_PARTICIPANT_HEADER_TEXT =
            "成年男子　　・　　成年女子\n\n少年男子　　・　　少年女子";

    @Test
    void exportForm24_realGeneratedOutput_hasOriginalHeaderTextAndNoStrayEllipses() throws Exception {
        int projectId = saveNewTrainingActivity();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportForm24(List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = findGeneratedForm24Sheet(wb);

            Cell d11 = sheet.getRow(10).getCell(3);
            assertEquals(FORM24_PARTICIPANT_HEADER_TEXT, d11.getStringCellValue(),
                    "実際に生成された出力のD11は原本どおりの2箇所改行文字列で、□を含まないはず");
            assertFalse(d11.getStringCellValue().contains("□"), "生成出力のD11に□が残っていないはず");

            // Take2 P4差し戻しNG-1: U11(右面)もD11と同じ静的見出しであり、populate24Side/clearSide24の
            // どちらからも書き換え対象になっていない。左面のみ活動を書き込む単独出力でも、右面のU11が
            // パイプライン全体を通して原本どおりの文字列を保つことを実生成帳票で確認する。
            Cell u11 = sheet.getRow(10).getCell(20);
            assertEquals(FORM24_PARTICIPANT_HEADER_TEXT, u11.getStringCellValue(),
                    "実際に生成された出力のU11も原本どおりの2箇所改行文字列で、□を含まないはず");
            assertFalse(u11.getStringCellValue().contains("□"), "生成出力のU11に□が残っていないはず");

            // Take2 P4差し戻しNG-2: P2指定のcol37-39・row6-17全体を実生成帳票で検査する
            // （row6-9は今回除去した余剰4個、row10-17は既存pruneStrayEllipses24が削除する想定8個）。
            List<int[]> ellipses = collectEllipseFromColRow(sheet);
            for (int[] cr : ellipses) {
                assertFalse(cr[0] >= 37 && cr[0] <= 39 && cr[1] >= 6 && cr[1] <= 17,
                        "生成出力にcol37-39・row6-17の余剰楕円が残っていないはず: col=" + cr[0] + " row=" + cr[1]);
            }
        }
    }

    private int saveNewTrainingActivity() {
        String suffix = "41-" + System.nanoTime();

        Project project = new Project();
        project.setName("強化練習");
        project.setBudgetTypeId(1);
        project.setTargetCategory("成年男子");
        project.setEventDate(LocalDate.of(2026, 5, 1));
        project.setLocationVenue("テスト会場" + suffix);
        project.setLocationAccommodation("テスト宿舎" + suffix);

        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setRentalCost(0);
        summary.setSuppliesCost(0);
        summary.setParkingCost(0);
        summary.setCompensationCost(0);
        summary.setServiceCost(0);
        summary.setTravelMiscCost(0);
        summary.setTravelMiscDays(0);

        ProjectParticipant p = new ProjectParticipant();
        p.setMemberName("参加者" + suffix);
        p.setMemberRole("選手");
        p.setMemberAge(20);
        p.setIsAccommodated(false);

        List<ProjectParticipant> participants = new ArrayList<>();
        participants.add(p);
        List<Expense> expenses = new ArrayList<>();
        expenses.add(new Expense());

        return projectService.saveProject(project, summary, participants, expenses, 18);
    }

    private Sheet findGeneratedForm24Sheet(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            if (wb.getSheetName(i).startsWith("2-4_")) return wb.getSheetAt(i);
        }
        fail("生成された2-4_シートが見つからない");
        return null;
    }

    private List<int[]> collectEllipseFromColRow(Sheet sheet) {
        List<int[]> result = new ArrayList<>();
        if (!(sheet instanceof XSSFSheet)) return result;
        XSSFDrawing drawing = ((XSSFSheet) sheet).getDrawingPatriarch();
        if (drawing == null) return result;
        CTDrawing ctd = drawing.getCTDrawing();
        for (int i = 0; i < ctd.sizeOfTwoCellAnchorArray(); i++) {
            CTTwoCellAnchor anchor = ctd.getTwoCellAnchorArray(i);
            if (!anchor.isSetSp() || anchor.getSp() == null || anchor.getSp().getSpPr() == null) continue;
            if (!anchor.getSp().getSpPr().isSetPrstGeom()) continue;
            String prst = anchor.getSp().getSpPr().getPrstGeom().getPrst().toString();
            if (!"ellipse".equals(prst)) continue;
            result.add(new int[]{anchor.getFrom().getCol(), anchor.getFrom().getRow()});
        }
        return result;
    }
}
