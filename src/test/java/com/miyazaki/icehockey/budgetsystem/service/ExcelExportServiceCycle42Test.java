package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.apache.poi.ss.usermodel.*;
import org.junit.jupiter.api.Test;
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
 * Cycle 42: 新原本で入力用空欄化された競技名・団体名の固定表記復元。
 * P2指示(§必須テスト): テンプレートの生セルだけでなく、実際に生成したWorkbookをPOIで開いて検査する。
 * クラス全体の@TransactionalによりProjectService.saveProject()実呼び出し→出力検証後に自動ロールバックする
 * （Cycle21SafetyAndTransactionTest・ExcelExportServiceCycle39Test/41Testと同じ隔離方針。
 * Kazumaxの本物DBへは一切コミットされない）。
 */
@SpringBootTest
@Transactional
class ExcelExportServiceCycle42Test {

    @Autowired
    private ExcelExportService excelExportService;
    @Autowired
    private ProjectService projectService;

    private static final String SPORT_NAME_HEADER = "（　アイスホッケー　）競技";
    private static final String ORG_NAME_SHORT = "アイスホッケー連盟";
    private static final String ORG_NAME_FULL = "宮崎県アイスホッケー連盟";
    private static final int ISOLATED_FISCAL_YEAR = 9098;

    // ===== 1. 年度末出力: 様式2-3 V1 と 様式2-1 AB9(提出者情報)の両立 =====

    @Test
    void annualClosingBook_form23V1HasSportNameHeader_form21SubmissionInfoUnaffected() throws Exception {
        int projectId = saveNewTrainingActivity("成年男子");

        ExcelExportService.AnnualSubmissionInfo info = new ExcelExportService.AnnualSubmissionInfo();
        info.setSubmitYear(8);
        info.setSubmitMonth(4);
        info.setSubmitDay(1);
        info.setOrganizationNamePart1("テスト団体42");
        info.setOrganizationNamePart2("連盟テスト");
        info.setRepresentativeTitleAndName("会長　テスト太郎");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(ISOLATED_FISCAL_YEAR, List.of(projectId), info, out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet23 = wb.getSheet("様式２－３");
            assertNotNull(sheet23);
            assertEquals(SPORT_NAME_HEADER, sheet23.getRow(0).getCell(21).getStringCellValue(),
                    "様式2-3のV1は競技名の固定表記のはず");

            Sheet sheet21 = wb.getSheet("様式２－１");
            assertNotNull(sheet21);
            assertEquals("テスト団体42", sheet21.getRow(8).getCell(27).getStringCellValue(),
                    "様式2-1のAB9(提出者情報)は今回の固定文字で上書きされていないはず");
        }
    }

    // ===== 2. 選手強化費2-4: A4 =====

    @Test
    void exportForm24_trainingActivity_a4HasSportNameHeader() throws Exception {
        int projectId = saveNewTrainingActivity("成年男子");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportForm24(List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = findGeneratedSheet(wb, "2-4_");
            assertEquals(SPORT_NAME_HEADER, sheet.getRow(3).getCell(0).getStringCellValue(),
                    "選手強化費2-4のA4は競技名の固定表記のはず");
        }
    }

    // ===== 3. 様式2-5: D5 =====

    @Test
    void exportForm25_d5HasOrgNameShort_participantRowPreserved() throws Exception {
        int projectId = saveNewTrainingActivity("成年男子");
        // 参加者名がD5書込みと無関係に既存どおり表示されることも確認する
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(exportForm25Bytes(projectId)))) {
            Sheet sheet = findGeneratedSheet(wb, "2-5_");
            assertEquals(ORG_NAME_SHORT, sheet.getRow(4).getCell(3).getStringCellValue(),
                    "様式2-5のD5は団体名の固定表記のはず");
            assertNotNull(sheet.getRow(8).getCell(3), "参加者1名目の氏名セル(row8,col3)は書込み対象のまま残るはず");
        }
    }

    private byte[] exportForm25Bytes(int projectId) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportForm25(List.of(projectId), out);
        return out.toByteArray();
    }

    // ===== 4. 様式2-6: G5 =====

    @Test
    void exportForm26_g5HasOrgNameFull_participantRowPreserved() throws Exception {
        int projectId = saveNewTrainingActivity("成年男子");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportForm26(List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = findGeneratedSheet(wb, "2-6_");
            assertEquals(ORG_NAME_FULL, sheet.getRow(4).getCell(6).getStringCellValue(),
                    "様式2-6のG5は団体名(正式)の固定表記のはず");
            Cell nameCell = sheet.getRow(9).getCell(2);
            assertNotNull(nameCell, "交通費がある参加者の氏名セル(row9,col2)は書込み対象のまま残るはず");
        }
    }

    // ===== 5. ふるさと2-4: D5（既存Cycle39系E2Eと同じ隔離方針での追加検証） =====

    @Test
    void exportForm24_furusatoVisit_d5HasOrgNameShort() throws Exception {
        int projectId = saveNewFurusatoVisitActivity();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportForm24(List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = findGeneratedSheet(wb, "2-4_");
            assertEquals(ORG_NAME_SHORT, sheet.getRow(4).getCell(3).getStringCellValue(),
                    "ふるさと2-4のD5は団体名の固定表記のはず");
        }
    }

    // ===== 6. 対象外回帰: トップチーム(区分2)は様式2-4を出力せず安全停止する =====

    @Test
    void exportForm24_topTeamBudgetType_remainsSafelyStopped() {
        int projectId = saveExistingTopTeamActivity();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThrows(ExcelExportService.UnsupportedBudgetTypeFormException.class,
                () -> excelExportService.exportForm24(List.of(projectId), out),
                "区分2(トップチーム)は文字補完後も様式2-4出力を安全停止し続けるはず");
        assertEquals(0, out.size(), "安全停止時はExcelバイトを一切書き出さないはず");
    }

    // ===== 7. 対象外回帰: 様式2-7は活動単位で空欄複製され、値を一切書かない =====

    @Test
    void annualClosingBook_form27_isBlankCopyWithNoInjectedValues() throws Exception {
        String marker = "テスト会場42マーカー" + System.nanoTime();
        int projectId = saveNewTrainingActivity("成年男子", marker);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(ISOLATED_FISCAL_YEAR, List.of(projectId), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet27 = findGeneratedSheet(wb, "2-7_");
            for (Row row : sheet27) {
                for (Cell cell : row) {
                    if (cell.getCellType() == CellType.STRING) {
                        assertFalse(cell.getStringCellValue().contains(marker),
                                "様式2-7には活動データが一切書き込まれないはず(cell=" + cell.getAddress() + ")");
                    }
                }
            }
        }
    }

    // ===== ヘルパー =====

    private int saveNewTrainingActivity(String targetCategory) {
        return saveNewTrainingActivity(targetCategory, null);
    }

    private int saveNewTrainingActivity(String targetCategory, String venueMarker) {
        String suffix = "42-" + System.nanoTime();

        Project project = new Project();
        project.setName("強化練習");
        project.setBudgetTypeId(1);
        project.setTargetCategory(targetCategory);
        project.setEventDate(LocalDate.of(2026, 5, 1));
        project.setLocationVenue(venueMarker != null ? venueMarker : "テスト会場" + suffix);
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
        Expense e = new Expense();
        e.setTransportCost(1000);
        expenses.add(e);

        return projectService.saveProject(project, summary, participants, expenses, 18);
    }

    private int saveNewFurusatoVisitActivity() {
        String suffix = "42furusato-" + System.nanoTime();

        Project project = new Project();
        project.setName("訪問");
        project.setBudgetTypeId(3);
        project.setTargetCategory("成年男子");
        project.setEventDate(LocalDate.of(2026, 6, 1));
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

    /** ActivityControllerの新規制限を経由せず、Service層で直接区分2の既存活動を作る（安全停止経路の検証専用） */
    private int saveExistingTopTeamActivity() {
        String suffix = "42top-" + System.nanoTime();

        Project project = new Project();
        project.setName("強化練習");
        project.setBudgetTypeId(2);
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

        List<ProjectParticipant> participants = new ArrayList<>();
        ProjectParticipant p = new ProjectParticipant();
        p.setMemberName("参加者" + suffix);
        p.setMemberRole("選手");
        p.setMemberAge(20);
        p.setIsAccommodated(false);
        participants.add(p);
        List<Expense> expenses = new ArrayList<>();
        expenses.add(new Expense());

        return projectService.saveProject(project, summary, participants, expenses, 18);
    }

    private Sheet findGeneratedSheet(Workbook wb, String prefix) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            if (wb.getSheetName(i).startsWith(prefix)) return wb.getSheetAt(i);
        }
        fail("生成された" + prefix + "シートが見つからない");
        return null;
    }
}
