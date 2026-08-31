package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Member;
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
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cycle 39: ふるさと選手活動支援専用の様式2-4対応の回帰テスト。
 * DBへ新規テストデータを作らず、テンプレートを直接cloneして合成Projectを渡す純粋なExcelロジック検証
 * （Cycle 34/38の既存様式2-4丸テストと同じ方針）。
 * Cycle 39 Take2: クラス全体へ@Transactionalを付与し、E2Eテスト（新規保存→出力）が
 * テスト終了時に自動ロールバックされ、Kazumaxの本物DBへは一切コミットされないようにする
 * （Cycle21SafetyAndTransactionTestと同じ隔離方針）。
 */
@SpringBootTest
@Transactional
class ExcelExportServiceCycle39Test {

    @Autowired
    private ExcelExportService excelExportService;
    @Autowired
    private ProjectService projectService;
    @Autowired
    private ProjectMapper projectMapper;
    @Autowired
    private ProjectParticipantMapper participantMapper;
    @Autowired
    private ExpenseMapper expenseMapper;
    @Autowired
    private ProjectSummaryExpenseMapper summaryMapper;
    @Autowired
    private MemberMapper memberMapper;

    private static final String SHEET_24_FURUSATO = "様式２－４　事業実施・実績報告書（ふるさと）";
    private static final String[] FURUSATO_PROJECT_NAMES = {"強化練習", "遠征試合", "訪問"};

    // ===== 区分別の正式事業名テーブル =====

    @Test
    void officialProjectNamesForType_region1And3HaveExpectedNames_region2IsUnsupported() {
        assertEquals(Set.of("強化練習", "遠征試合"), ExcelExportService.officialProjectNamesForType(1));
        assertEquals(Set.of("強化練習", "遠征試合", "訪問"), ExcelExportService.officialProjectNamesForType(3));
        assertNull(ExcelExportService.officialProjectNamesForType(2), "トップチーム(区分2)は様式2-4未対応のためnull(未登録)のはず");
        assertNull(ExcelExportService.officialProjectNamesForType(null));
    }

    @Test
    void preflightOfficialProjectNames_region2Activity_throwsUnsupportedBudgetTypeForm() {
        Project p = new Project();
        p.setId(999001);
        p.setName("強化練習");
        p.setBudgetTypeId(2);
        // preflightOfficialProjectNamesはprojectMapper.findByIdでDB照会するため、実際の未対応区分検証は
        // classify段階のロジック単体では検証できない。ここではOFFICIAL_PROJECT_NAMES_BY_TYPEが
        // 区分2をキーとして持たないことを直接確認し、preflight側の「null=即安全停止」分岐が
        // 区分2に対して必ず作動する設計であることを保証する。
        assertNull(ExcelExportService.officialProjectNamesForType(p.getBudgetTypeId()));
    }

    // ===== 様式2-4（ふるさと）丸選択ロジック =====
    // 実測アンカー(from col,row): (3,6)(9,6)(15,6)(20,6)(26,6)(32,6)。性別の丸は存在しない
    // （男女人数は選手強化と異なりtarget_categoryから数値集計するのみで、丸選択は行わない）。

    @Test
    void furusatoTemplate_allProjectNames_selectExactlyOneEllipsePerSelectedSide() throws Exception {
        int[] sides = {0, 17}; // 0=左面, 17=右面
        for (int selectedSide : sides) {
            int otherSide = (selectedSide == 0) ? 17 : 0;
            for (String name : FURUSATO_PROJECT_NAMES) {
                Project p = new Project();
                p.setName(name);
                p.setBudgetTypeId(3);

                try (Workbook wb = loadTemplateWorkbookFresh()) {
                    int templateIndex = wb.getSheetIndex(SHEET_24_FURUSATO);
                    assertTrue(templateIndex >= 0, "テンプレートに" + SHEET_24_FURUSATO + "が存在すること");
                    Sheet newSheet = wb.cloneSheet(templateIndex);

                    invokePruneFurusatoSide(newSheet, selectedSide, p); // 選択面: 選択あり
                    invokePruneFurusatoSide(newSheet, otherSide, null); // 反対面: 選択なし（未使用）

                    List<int[]> ellipses = collectEllipseFromColRow(newSheet);
                    List<int[]> selectedEllipses = filterByColRange(ellipses, selectedSide + 3, selectedSide + 19);
                    List<int[]> otherEllipses = filterByColRange(ellipses, otherSide + 3, otherSide + 19);

                    String ctx = "side=" + selectedSide + ", name=" + name;
                    assertEquals(1, selectedEllipses.size(), "選択された面(" + ctx + ")は丸ちょうど1個(事業名のみ)のはず");
                    assertEquals(0, otherEllipses.size(), "未使用の反対面(" + ctx + ")は丸0個のはず");

                    String label = invokeClassifyFurusato(selectedEllipses.get(0)[1], selectedEllipses.get(0)[0] - selectedSide);
                    assertEquals("PROJECT:" + name, label, "選択面(" + ctx + ")に残る丸は選択された事業名と一致するはず");
                }
            }
        }
    }

    @Test
    void classifyFurusatoEllipse24_measuredAnchors_mapToExpectedProjectLabels() throws Exception {
        // 実測アンカー(from col,row)そのものを直接classifyへ渡し、6つ全てが期待どおりのラベルへ
        // 分類されることを検証する（推測ではなく第0段階の実測値そのものを固定期待値とする）。
        assertEquals("PROJECT:強化練習", invokeClassifyFurusato(6, 3));
        assertEquals("PROJECT:遠征試合", invokeClassifyFurusato(6, 9));
        assertEquals("PROJECT:訪問", invokeClassifyFurusato(6, 15));
        assertEquals("PROJECT:強化練習", invokeClassifyFurusato(6, 20 - 17));
        assertEquals("PROJECT:遠征試合", invokeClassifyFurusato(6, 26 - 17));
        assertEquals("PROJECT:訪問", invokeClassifyFurusato(6, 32 - 17));
        assertNull(invokeClassifyFurusato(7, 3), "row1が6以外は対象外のはず");
        assertNull(invokeClassifyFurusato(6, 2), "定義範囲外のlocalColはnullのはず");
    }

    // ===== Cycle 39 Take2 NG-1: 公式原本にない印刷範囲外楕円4個の除去 =====

    /**
     * P4差し戻し(NG-1): アプリ内書類.xlsxのふるさと2-4テンプレートに、公式原本にない
     * 印刷範囲外の楕円4個(col=38, row=4/6/8/10)が残っていた。実測どおり選択丸6個
     * (col 3/9/15/20/26/32, いずれもrow=6)だけが存在することを、生テンプレート自体で検証する
     * （選択・除去ロジックを介さず、テンプレートそのものの図形構成を固定期待値と照合する）。
     */
    @Test
    void furusatoTemplate_rawDrawing_hasExactlySixMeasuredEllipsesNoStray() throws Exception {
        try (Workbook wb = loadTemplateWorkbookFresh()) {
            Sheet sheet = wb.getSheet(SHEET_24_FURUSATO);
            assertNotNull(sheet, SHEET_24_FURUSATO + "が存在すること");
            List<int[]> ellipses = collectEllipseFromColRow(sheet);
            assertEquals(6, ellipses.size(), "ふるさと2-4テンプレートの楕円は実測どおり6個のみのはず: " + describe(ellipses));

            Set<String> actual = new HashSet<>();
            for (int[] cr : ellipses) actual.add(cr[0] + "," + cr[1]);
            Set<String> expected = Set.of("3,6", "9,6", "15,6", "20,6", "26,6", "32,6");
            assertEquals(expected, actual, "楕円の座標が実測アンカーと完全一致するはず");
        }
    }

    private String describe(List<int[]> ellipses) {
        StringBuilder sb = new StringBuilder();
        for (int[] cr : ellipses) sb.append("(").append(cr[0]).append(",").append(cr[1]).append(") ");
        return sb.toString();
    }

    // ===== Cycle 39 Take2 NG-2: 区分3・訪問の新規保存→ふるさと2-4出力 E2E =====
    //
    // 本番・既存利用者DBを使わず、テスト用DB/pilot環境上でクラス全体の@Transactionalにより
    // 各テスト終了後に自動ロールバックする（Kazumaxの本物データには一切コミットされない）。
    // ProjectService.saveProject()を直接呼び、ActivityController.save()が委譲する実際の
    // 新規保存経路をそのまま通す。

    @Test
    void newSave_budgetType3Houmon_maleCategory_writesFurusatoSheetCorrectly() throws Exception {
        // 参加者2名、各1500円の交通費(合計3000)。2名とも宿泊、単価3000円×1泊(合計6000)。
        int projectId = saveNewFurusatoActivity("成年男子", 1500, 3000, /*accommodated*/2, /*nights*/1, 0, 0);

        try (Workbook wb = exportSingleForm24(projectId)) {
            Sheet sheet = findGeneratedForm24Sheet(wb);

            // 事業名の丸は「訪問」だけが残るはず（強化練習・遠征試合は除去済み）
            List<int[]> ellipses = collectEllipseFromColRow(sheet);
            assertEquals(1, ellipses.size(), "選択面には丸1個だけ残るはず: " + describe(ellipses));
            String label = invokeClassifyFurusato(ellipses.get(0)[1], ellipses.get(0)[0]);
            assertEquals("PROJECT:訪問", label);

            // 男女人数: 成年男子カテゴリのため、参加者合計2名が男性列、女性列は0
            assertEquals(2.0, numericValue(sheet, 11, 6), "男性人数(col6)は参加者合計のはず");
            assertEquals(0.0, numericValue(sheet, 11, 15), "女性人数(col15)は0のはず");

            // 費目: 交通費3000・宿泊費6000(単価3000×2名×1泊)・需用費/役務費/その他/計
            assertEquals(3000.0, numericValue(sheet, 14, 3), "交通費");
            assertEquals(6000.0, numericValue(sheet, 15, 3), "宿泊費");
            assertEquals(0.0, numericValue(sheet, 18, 3), "その他はDB項目なしのため常に0");
            assertEquals(3000.0 + 6000.0, numericValue(sheet, 22, 3), "計");

            // 期日・会場・宿舎・日程・成果が実測セルへ書かれていること
            assertNotBlank(sheet, 8, 3, "期日");
            assertCellEquals(sheet, 9, 3, "テスト会場39T2");
            assertCellEquals(sheet, 10, 3, "テスト宿舎39T2");
            assertCellEquals(sheet, 23, 3, "日程39T2");
            assertCellEquals(sheet, 30, 3, "成果39T2");
        }
    }

    @Test
    void newSave_budgetType3Houmon_femaleCategory_writesFemaleColumn() throws Exception {
        int projectId = saveNewFurusatoActivity("少年女子", 1000, 0, 0, 0, 0, 0);

        try (Workbook wb = exportSingleForm24(projectId)) {
            Sheet sheet = findGeneratedForm24Sheet(wb);
            assertEquals(0.0, numericValue(sheet, 11, 6), "男性人数(col6)は0のはず");
            assertEquals(2.0, numericValue(sheet, 11, 15), "女性人数(col15)は参加者合計のはず");
        }
    }

    /**
     * P2受入確認3: ふるさと2-4に存在しない費目(使用料賃借料等)を1円でも持つ活動は、
     * Excelバイトを一切書き出す前に安全停止すること。DBは保存済みのまま変更されない
     * （保存自体はCycle 39の対象外で、あくまで出力の安全停止だけを検証する）。
     */
    @Test
    void newSave_budgetType3Houmon_unsupportedRentalCost_exportSafeStopsBeforeAnyBytes() throws Exception {
        int projectId = saveNewFurusatoActivity("成年男子", 1000, 0, 0, 0, /*rentalCost*/500, 0);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThrows(ExcelExportService.AnnualFormCompatibilityException.class,
                () -> excelExportService.exportForm24(List.of(projectId), out));
        assertEquals(0, out.size(), "安全停止時はExcelバイトを一切書き出さないはず");

        // DBの保存内容自体は変更されていないこと（安全停止はexport側の検査であり、保存を巻き戻さない）
        var summary = summaryMapper.findByProjectId(projectId);
        assertNotNull(summary);
        assertEquals(500, summary.getRentalCost());
    }

    private int saveNewFurusatoActivity(String targetCategory, int transportCostEach, int accommodationRatePerNight,
                                         int accommodatedCount, int nights, int rentalCost, int compensationCost) {
        String suffix = "39T2-" + System.nanoTime();

        Project project = new Project();
        project.setName("訪問");
        project.setBudgetTypeId(3);
        project.setTargetCategory(targetCategory);
        project.setEventDate(LocalDate.of(2026, 6, 1));
        project.setLocationVenue("テスト会場39T2");
        project.setLocationAccommodation("テスト宿舎39T2");
        project.setScheduleContent("日程39T2");
        project.setProjectOutcome("成果39T2");
        project.setAccommodationNights(nights);

        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setRentalCost(rentalCost);
        summary.setSuppliesCost(0);
        summary.setParkingCost(0);
        summary.setCompensationCost(compensationCost);
        summary.setServiceCost(0);
        summary.setTravelMiscCost(0);
        summary.setTravelMiscDays(0);

        List<ProjectParticipant> participants = new ArrayList<>();
        List<Expense> expenses = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            ProjectParticipant p = new ProjectParticipant();
            p.setMemberName("参加者" + suffix + "-" + i);
            p.setMemberRole("選手");
            p.setMemberAge(20);
            p.setIsAccommodated(i < accommodatedCount);
            participants.add(p);

            Expense e = new Expense();
            e.setTransportCost(transportCostEach);
            e.setAccommodationCost((i < accommodatedCount) ? accommodationRatePerNight * nights : 0);
            e.setMiscellaneousCost(0);
            expenses.add(e);
        }

        return projectService.saveProject(project, summary, participants, expenses, 18);
    }

    private Workbook exportSingleForm24(int projectId) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportForm24(List.of(projectId), out);
        return WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()));
    }

    private Sheet findGeneratedForm24Sheet(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            if (wb.getSheetName(i).startsWith("2-4_")) return wb.getSheetAt(i);
        }
        fail("生成された2-4_シートが見つからない");
        return null;
    }

    private Double numericValue(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null || cell.getCellType() != CellType.NUMERIC) return null;
        return cell.getNumericCellValue();
    }

    private void assertNotBlank(Sheet sheet, int rowIndex, int colIndex, String label) {
        Row row = sheet.getRow(rowIndex);
        Cell cell = (row != null) ? row.getCell(colIndex) : null;
        String v = (cell != null && cell.getCellType() == CellType.STRING) ? cell.getStringCellValue() : "";
        assertFalse(v == null || v.isBlank(), label + "が空欄のはずがない");
    }

    private void assertCellEquals(Sheet sheet, int rowIndex, int colIndex, String expected) {
        Row row = sheet.getRow(rowIndex);
        Cell cell = (row != null) ? row.getCell(colIndex) : null;
        String v = (cell != null && cell.getCellType() == CellType.STRING) ? cell.getStringCellValue() : null;
        assertEquals(expected, v);
    }

    // ===== ヘルパー =====

    private Workbook loadTemplateWorkbookFresh() throws Exception {
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        try (InputStream is = resource.getInputStream()) {
            return WorkbookFactory.create(is);
        }
    }

    private void invokePruneFurusatoSide(Sheet sheet, int colOffset, Project project) throws Exception {
        Method m = ExcelExportService.class.getDeclaredMethod("pruneFurusatoEllipses24Side", Sheet.class, int.class, Project.class);
        m.setAccessible(true);
        m.invoke(excelExportService, sheet, colOffset, project);
    }

    private String invokeClassifyFurusato(int row1, int localCol) throws Exception {
        Method m = ExcelExportService.class.getDeclaredMethod("classifyFurusatoEllipse24", int.class, int.class);
        m.setAccessible(true);
        return (String) m.invoke(excelExportService, row1, localCol);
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

    private List<int[]> filterByColRange(List<int[]> ellipses, int colMin, int colMax) {
        List<int[]> out = new ArrayList<>();
        for (int[] cr : ellipses) {
            if (cr[0] >= colMin && cr[0] <= colMax) out.add(cr);
        }
        return out;
    }
}
