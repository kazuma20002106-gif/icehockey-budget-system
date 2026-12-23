package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Cycle 32: Docker pilot DBへ実データ（参加者・費用）を作成せず、Mockitoモックだけで
 * 人数上限preflightと宿泊費内訳の割り切れガードを検証する（P2指示: DB書込禁止のためunit testで代替）。
 */
class ExcelExportServiceCycle32Test {

    private ExcelExportService service;
    private ProjectMapper projectMapper;
    private ProjectSummaryExpenseMapper summaryMapper;
    private ProjectParticipantMapper participantMapper;
    private ExpenseMapper expenseMapper;
    private UserSettingService userSettingService;
    private BudgetAllocationMapper budgetAllocationMapper;
    private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;

    @BeforeEach
    void setUp() {
        service = new ExcelExportService();
        projectMapper = mock(ProjectMapper.class);
        summaryMapper = mock(ProjectSummaryExpenseMapper.class);
        participantMapper = mock(ProjectParticipantMapper.class);
        expenseMapper = mock(ExpenseMapper.class);
        userSettingService = mock(UserSettingService.class);
        budgetAllocationMapper = mock(BudgetAllocationMapper.class);
        yearlyBudgetIncomeMapper = mock(YearlyBudgetIncomeMapper.class);
        ReflectionTestUtils.setField(service, "projectMapper", projectMapper);
        ReflectionTestUtils.setField(service, "summaryMapper", summaryMapper);
        ReflectionTestUtils.setField(service, "participantMapper", participantMapper);
        ReflectionTestUtils.setField(service, "expenseMapper", expenseMapper);
        ReflectionTestUtils.setField(service, "userSettingService", userSettingService);
        ReflectionTestUtils.setField(service, "budgetAllocationMapper", budgetAllocationMapper);
        ReflectionTestUtils.setField(service, "yearlyBudgetIncomeMapper", yearlyBudgetIncomeMapper);
        when(budgetAllocationMapper.findByFiscalYear(org.mockito.ArgumentMatchers.anyInt())).thenReturn(new ArrayList<>());
        when(yearlyBudgetIncomeMapper.findByFiscalYear(org.mockito.ArgumentMatchers.anyInt())).thenReturn(new ArrayList<>());
    }

    // ===== preflightCapacity: 様式2-5 (全参加者28名以下) =====

    @Test
    void preflightCapacity_form25_28participants_passes() {
        stubParticipantCount(1, 28);
        assertDoesNotThrow(() -> service.preflightCapacity(List.of(1), true, false));
    }

    @Test
    void preflightCapacity_form25_29participants_throwsForm25Code() {
        stubParticipantCount(1, 29);
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.preflightCapacity(List.of(1), true, false));
        assertEquals("form25_capacity", ex.getCode());
    }

    // ===== preflightCapacity: 様式2-6 (費用あり参加者10名以下) =====

    @Test
    void preflightCapacity_form26_10costParticipants_passes() {
        stubCostParticipants(1, 10, 500, 0, 0);
        assertDoesNotThrow(() -> service.preflightCapacity(List.of(1), false, true));
    }

    @Test
    void preflightCapacity_form26_11costParticipants_throwsForm26Code() {
        stubCostParticipants(1, 11, 500, 0, 0);
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.preflightCapacity(List.of(1), false, true));
        assertEquals("form26_capacity", ex.getCode());
    }

    @Test
    void preflightCapacity_form26_countsMiscOnlyParticipants() {
        // 交通費・宿泊費が0でも個人雑費だけ1円以上あれば対象数に含める
        stubCostParticipants(1, 11, 0, 0, 1);
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.preflightCapacity(List.of(1), false, true));
        assertEquals("form26_capacity", ex.getCode());
    }

    @Test
    void preflightCapacity_bothChecksRequested_violationUsesCombinedCode() {
        stubParticipantCount(1, 29);
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.preflightCapacity(List.of(1), true, true));
        assertEquals("form_capacity", ex.getCode());
    }

    private void stubParticipantCount(int projectId, int count) {
        List<ProjectParticipant> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ProjectParticipant p = new ProjectParticipant();
            p.setId(1000 + i);
            list.add(p);
        }
        when(participantMapper.findByProjectId(projectId)).thenReturn(list);
    }

    private void stubCostParticipants(int projectId, int count, int transport, int accommodation, int misc) {
        List<ProjectParticipant> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ProjectParticipant p = new ProjectParticipant();
            p.setId(2000 + i);
            list.add(p);
        }
        when(participantMapper.findByProjectId(projectId)).thenReturn(list);
        for (ProjectParticipant p : list) {
            Expense e = new Expense();
            e.setTransportCost(transport);
            e.setAccommodationCost(accommodation);
            e.setMiscellaneousCost(misc);
            when(expenseMapper.findByProjectParticipantId(p.getId())).thenReturn(List.of(e));
        }
    }

    // ===== Cycle 36 F-5: 非正式な活動名(コピー等)での様式2-4出力を安全停止する =====

    @Test
    void preflightOfficialProjectNames_trainingName_passes() {
        Project p = new Project();
        p.setId(1);
        p.setBudgetTypeId(1); // Cycle 39: 区分ごとの正式名テーブルへ変更されたため、区分1を明示する
        p.setName("強化練習");
        when(projectMapper.findById(1)).thenReturn(p);
        assertDoesNotThrow(() -> service.preflightOfficialProjectNames(List.of(1)));
    }

    @Test
    void preflightOfficialProjectNames_expeditionName_passes() {
        Project p = new Project();
        p.setId(1);
        p.setBudgetTypeId(1);
        p.setName("遠征試合");
        when(projectMapper.findById(1)).thenReturn(p);
        assertDoesNotThrow(() -> service.preflightOfficialProjectNames(List.of(1)));
    }

    @Test
    void preflightOfficialProjectNames_copiedName_throws() {
        Project p = new Project();
        p.setId(1);
        p.setBudgetTypeId(1);
        p.setName("[コピー] 強化練習");
        when(projectMapper.findById(1)).thenReturn(p);
        assertThrows(ExcelExportService.NonOfficialProjectNameException.class,
                () -> service.preflightOfficialProjectNames(List.of(1)));
    }

    @Test
    void preflightOfficialProjectNames_nullName_throws() {
        Project p = new Project();
        p.setId(1);
        p.setBudgetTypeId(1);
        when(projectMapper.findById(1)).thenReturn(p);
        assertThrows(ExcelExportService.NonOfficialProjectNameException.class,
                () -> service.preflightOfficialProjectNames(List.of(1)));
    }

    @Test
    void preflightOfficialProjectNames_oneOfMultipleIsNonOfficial_throws() {
        Project ok = new Project();
        ok.setId(1);
        ok.setBudgetTypeId(1);
        ok.setName("強化練習");
        Project bad = new Project();
        bad.setId(2);
        bad.setBudgetTypeId(1);
        bad.setName("[コピー] 遠征試合");
        when(projectMapper.findById(1)).thenReturn(ok);
        when(projectMapper.findById(2)).thenReturn(bad);
        assertThrows(ExcelExportService.NonOfficialProjectNameException.class,
                () -> service.preflightOfficialProjectNames(List.of(1, 2)));
    }

    @Test
    void exportForm24_nonOfficialProjectName_throwsBeforeWritingAnyBytes() {
        Project bad = new Project();
        bad.setId(1);
        bad.setName("[コピー] 強化練習");
        bad.setBudgetTypeId(1);
        bad.setTargetCategory("成年男子");
        bad.setEventDate(LocalDate.of(2026, 5, 10));
        when(projectMapper.findById(1)).thenReturn(bad);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThrows(ExcelExportService.NonOfficialProjectNameException.class,
                () -> service.exportForm24(List.of(1), out));
        assertEquals(0, out.size(), "非正式名の場合はExcel生成前に停止し、1バイトも書き込まれないこと");
    }

    // ===== Cycle32 Take2 NG-2対応: 上限超過時は出力streamへ1バイトも書かないことを確認 =====

    @Test
    void exportForm25_29participants_throwsAndWritesNothing() {
        stubParticipantCount(1, 29);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.exportForm25(List.of(1), out));
        assertEquals("form25_capacity", ex.getCode());
        assertEquals(0, out.size(), "上限超過時は出力streamへ1バイトも書き込まれないこと");
    }

    @Test
    void exportForm26_11costParticipants_throwsAndWritesNothing() {
        // 交通費・宿泊費は0円、個人雑費だけで11人を超過させる（個人雑費のみの参加者も対象に含む）
        stubCostParticipants(1, 11, 0, 0, 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.exportForm26(List.of(1), out));
        assertEquals("form26_capacity", ex.getCode());
        assertEquals(0, out.size(), "上限超過時は出力streamへ1バイトも書き込まれないこと");
    }

    @Test
    void exportAllFormsForProjects_capacityExceeded_writesNothing() {
        stubSingleProjectForAnnualPath(1, "成年男子");
        stubParticipantCount(1, 29);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.exportAllFormsForProjects(List.of(1), out));
        assertEquals("form_capacity", ex.getCode());
        assertEquals(0, out.size(), "exportAllFormsForProjectsも上限超過時は出力streamへ1バイトも書き込まれないこと");
    }

    @Test
    void exportAnnualClosingBook_capacityExceeded_writesNothing() throws Exception {
        stubSingleProjectForAnnualPath(1, "成年男子");
        stubCostParticipants(1, 11, 500, 0, 0);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelExportService.ExcelCapacityExceededException ex = assertThrows(
                ExcelExportService.ExcelCapacityExceededException.class,
                () -> service.exportAnnualClosingBook(2026, List.of(1), out));
        assertEquals("form_capacity", ex.getCode());
        assertEquals(0, out.size(), "年度末出力も上限超過時は出力streamへ1バイトも書き込まれないこと");
    }

    /** exportAllFormsForProjects/exportAnnualClosingBookの経路で必要な最小限のプロジェクト情報を用意する */
    private void stubSingleProjectForAnnualPath(int projectId, String targetCategory) {
        Project project = new Project();
        project.setId(projectId);
        project.setBudgetTypeId(1);
        project.setTargetCategory(targetCategory);
        project.setEventDate(LocalDate.of(2026, 5, 10));
        project.setName("強化練習"); // Cycle 36 F-5: 様式2-4を含む生成は正式名のみ許可される
        when(projectMapper.findById(projectId)).thenReturn(project);
        when(summaryMapper.findByProjectId(projectId)).thenReturn(null);
        when(userSettingService.getActiveUser()).thenReturn(null);
    }

    // ===== 様式2-4 宿泊費内訳: 割り切れる場合は表示、割り切れない場合は3セル空欄 =====

    private static final String SHEET_24 = "様式２－４　事業実施・実績報告書（選手強化費）";

    @Test
    void exportForm24_accommodationDivisibleEvenly_showsBreakdown() throws Exception {
        AccommodationBreakdown b = exportForm24AndReadBreakdown(9000);
        // rateCol=8, countCol=13, daysCol=17 (colOffset=0側)
        assertEquals(3000.0, b.rate, "9000/(3人×1泊)=3000のはず");
        assertEquals(3.0, b.count);
        assertEquals(1.0, b.nights);
        assertEquals(9000.0, b.total, "宿泊費合計セルは常に正しい合計を保持");
    }

    @Test
    void exportForm24_accommodationNotDivisible_blanksBreakdownButKeepsTotal() throws Exception {
        AccommodationBreakdown b = exportForm24AndReadBreakdown(10001);
        assertNull(b.rate, "割り切れない場合は単価セルを空欄にする");
        assertNull(b.count, "割り切れない場合は人数セルを空欄にする");
        assertNull(b.nights, "割り切れない場合は泊数セルを空欄にする");
        assertEquals(10001.0, b.total, "宿泊費合計セルは丸めず元の値のまま");
    }

    /** try-with-resourcesを抜けた後もWorkbookのセルを参照し続けるのは安全でないため、
     * try内で読み取りまで完了させたプリミティブ値だけを持ち出す。 */
    private static class AccommodationBreakdown {
        Double rate;
        Double count;
        Double nights;
        Double total;
    }

    private AccommodationBreakdown exportForm24AndReadBreakdown(int accommodationCostPerPersonTotal) throws Exception {
        Project project = new Project();
        project.setId(1);
        project.setBudgetTypeId(1);
        project.setTargetCategory("成年男子");
        project.setEventDate(LocalDate.of(2026, 5, 10));
        project.setAccommodationNights(1);
        project.setName("強化練習"); // Cycle 36 F-5: 様式2-4を含む生成は正式名のみ許可される
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);

        List<ProjectParticipant> participants = new ArrayList<>();
        int perPerson = accommodationCostPerPersonTotal / 3;
        int remainder = accommodationCostPerPersonTotal - perPerson * 3;
        for (int i = 0; i < 3; i++) {
            ProjectParticipant p = new ProjectParticipant();
            p.setId(3000 + i);
            p.setMemberRole("選手");
            p.setIsAccommodated(true);
            participants.add(p);
        }
        when(participantMapper.findByProjectId(1)).thenReturn(participants);
        for (int i = 0; i < 3; i++) {
            Expense e = new Expense();
            e.setAccommodationCost(perPerson + (i == 0 ? remainder : 0));
            when(expenseMapper.findByProjectParticipantId(3000 + i)).thenReturn(List.of(e));
        }
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = null;
            for (Sheet s : wb) {
                if (s.getSheetName().startsWith("2-4_")) { sheet = s; break; }
            }
            assertTrue(sheet != null, "2-4シートが生成されていること");
            AccommodationBreakdown b = new AccommodationBreakdown();
            b.rate = numericOrNull(sheet, 21, 8);
            b.count = numericOrNull(sheet, 21, 13);
            b.nights = numericOrNull(sheet, 21, 17);
            b.total = numericOrNull(sheet, 21, 3);
            return b;
        }
    }

    // ===== 印刷設定: 2-4/2-5/2-6の印刷範囲・用紙・向き・倍率・fitToPage =====

    @Test
    void exportForm24_printSettingsAreRestoredAfterClone() throws Exception {
        Project project = new Project();
        project.setId(1);
        project.setBudgetTypeId(1);
        project.setTargetCategory("成年男子");
        project.setEventDate(LocalDate.of(2026, 5, 10));
        project.setName("強化練習"); // Cycle 36 F-5: 様式2-4を含む生成は正式名のみ許可される
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            // Cycle 38 Stage2: 新原本の印刷範囲はA1:AK46（openpyxlで実ファイルのpage_setupを確認済み）。
            assertTrue(wb.getPrintArea(0).endsWith("!A1:AK46") || wb.getPrintArea(0).equals("A1:AK46"),
                    "printArea=" + wb.getPrintArea(0));
            assertEquals(PrintSetup.A4_PAPERSIZE, sheet.getPrintSetup().getPaperSize());
            assertTrue(!sheet.getPrintSetup().getLandscape(), "2-4は縦向き");
            assertEquals((short) 84, sheet.getPrintSetup().getScale());
            assertTrue(!sheet.getFitToPage(), "2-4はfitToPage=false");
        }
    }

    // ===== 様式2-4テンプレート外側(AL〜AN列・11〜18行)の未使用楕円削除 =====

    /**
     * Cycle 38 Stage2: 新原本(①宮崎国スポ強化戦略プロジェクト.xlsx)を実測した結果、様式2-4シートには
     * 印刷範囲外(col37-39,row10-17)に8個の楕円（col=38, row=8/10/12/14/16の各2個＋row6の一部を含む
     * クラスタ）が存在する。これは旧原本の「Cycle 34 F-3移植」で解消された破損楕円とは別物（新原本固有の
     * 装飾または未使用図形）だが、pruneStrayEllipses24が同じ範囲を対象にしているため出力時には
     * 引き続き正しく除去される。ベースラインは8個が正しい現状値である。
     */
    @Test
    void exportForm24_strayEllipsesOutsidePrintAreaAreRemoved_exactlyEight() throws Exception {
        int baselineStrayCount;
        try (java.io.InputStream is = new org.springframework.core.io.ClassPathResource("書類.xlsx").getInputStream();
             Workbook wb = WorkbookFactory.create(is)) {
            Sheet templateSheet = wb.getSheet(SHEET_24);
            baselineStrayCount = countEllipsesInRange(templateSheet, 37, 39, 10, 17);
        }
        assertEquals(8, baselineStrayCount,
                "新原本の印刷範囲外(col37-39,row10-17)には未使用楕円が8個あるはず（現状値）");

        Project project = new Project();
        project.setId(1);
        project.setBudgetTypeId(1);
        project.setTargetCategory("成年男子");
        project.setEventDate(LocalDate.of(2026, 5, 10));
        project.setName("強化練習"); // Cycle 36 F-5: 様式2-4を含む生成は正式名のみ許可される
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertEquals(0, countEllipsesInRange(sheet, 37, 39, 10, 17),
                    "出力後は印刷範囲外の未使用楕円が0個であること");
        }
    }

    /**
     * Cycle 38 Stage2 Take2: 選手強化費2-4の選択丸をKazumaxが丸を追加した最新の公式原本
     * （①宮崎国スポ強化戦略プロジェクト.xlsx、2026-08-31保存）から実測・移植した。
     * anchor座標(0-indexed): 左面(5,7)(12,7)(5,10)(12,10)(5,11)(12,11)、
     * 右面(22,7)(29,7)(22,10)(29,10)(22,11)(29,11)。座標・サイズ・線・塗りは移植元のまま、
     * 新規に座標計算していない。既存のpruneTemplateEllipses24Side（keep判定）はこの座標に対して
     * 元から正しく機能するため、変更していない。
     */
    @Test
    void exportForm24_keepMatchingSelectionCircle_survivesStrayPruning() throws Exception {
        Project project = new Project();
        project.setId(1);
        project.setBudgetTypeId(1);
        project.setTargetCategory("成年男子"); // 原本に実在するCATEGORY丸
        project.setEventDate(LocalDate.of(2026, 5, 10));
        // Cycle 36 F-5: 様式2-4を含む生成は正式名のみ許可されるため、正式名「強化練習」を設定する。
        // 原本にはPROJECT:強化練習の丸も実在するため、CATEGORY丸と合わせて2個keepされるのが正しい挙動。
        project.setName("強化練習");
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertEquals(2, countEllipsesInRange(sheet, 4, 17, 0, 47),
                    "targetCategory=成年男子とPROJECT=強化練習の両方に一致するLEFT側の選択丸が残っているはず");
            assertEquals(0, countEllipsesInRange(sheet, 21, 34, 0, 47),
                    "対象プロジェクトのないRIGHT側は選択丸も全て消えるはず");
            assertEquals(0, countEllipsesInRange(sheet, 37, 39, 10, 17),
                    "印刷範囲外の未使用楕円は0個であること");
        }
    }

    /** 指定した列・行範囲にあるellipse図形の個数を数える（サービス側のprivateロジックとは独立した検証用実装） */
    private int countEllipsesInRange(Sheet sheet, int colMin, int colMax, int rowMin, int rowMax) {
        if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) return 0;
        org.apache.poi.xssf.usermodel.XSSFSheet xssfSheet = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
        org.apache.poi.xssf.usermodel.XSSFDrawing drawing = xssfSheet.getDrawingPatriarch();
        if (drawing == null) return 0;
        org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTDrawing ctd = drawing.getCTDrawing();
        int count = 0;
        for (int i = 0; i < ctd.sizeOfTwoCellAnchorArray(); i++) {
            org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor anchor = ctd.getTwoCellAnchorArray(i);
            int col1 = anchor.getFrom().getCol();
            int row1 = anchor.getFrom().getRow();
            if (col1 < colMin || col1 > colMax) continue;
            if (row1 < rowMin || row1 > rowMax) continue;
            if (!anchor.isSetSp()) continue;
            var sp = anchor.getSp();
            if (sp == null || sp.getSpPr() == null || !sp.getSpPr().isSetPrstGeom()) continue;
            var prst = sp.getSpPr().getPrstGeom().getPrst();
            if (prst != null && prst.intValue() == org.openxmlformats.schemas.drawingml.x2006.main.STShapeType.INT_ELLIPSE) {
                count++;
            }
        }
        return count;
    }

    private Double numericOrNull(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null || cell.getCellType() == CellType.BLANK) return null;
        if (cell.getCellType() != CellType.NUMERIC) return null;
        return cell.getNumericCellValue();
    }

    // ===== 緊急差し戻し: 様式2-4 参加人員「計」・任意3項目NULL・施設等経費5項目の原本値残存 =====
    //
    // Kazumax実機出力で「指導者0名・選手2名」なのに「計3名」と表示される不一致（原本の固定値残存）
    // が見つかり、横断監査で任意入力欄NULL時の過去文言残存・summary欠損時の施設等経費原本値残存も
    // 確定した。3件とも書類.xlsxを一切変更せず、ExcelExportService側の出力ロジックだけで解消する。

    private Project baseProject24(int id, String category) {
        Project project = new Project();
        project.setId(id);
        project.setBudgetTypeId(1);
        project.setTargetCategory(category);
        project.setEventDate(LocalDate.of(2026, 5, 10));
        // Cycle 36 F-5: 様式2-4を含む生成は正式名(強化練習/遠征試合)のみ許可されるため、
        // この単体テスト群の対象外である活動名検証で誤って弾かれないよう正式名を設定する。
        project.setName("強化練習");
        return project;
    }

    private ProjectParticipant coachParticipant(int id) {
        ProjectParticipant p = new ProjectParticipant();
        p.setId(id);
        p.setMemberRole("指導者");
        p.setIsAccommodated(false);
        return p;
    }

    private ProjectParticipant playerParticipant(int id) {
        ProjectParticipant p = new ProjectParticipant();
        p.setId(id);
        p.setMemberRole("選手");
        p.setIsAccommodated(false);
        return p;
    }

    private Sheet firstForm24Sheet(Workbook wb) {
        for (Sheet s : wb) {
            if (s.getSheetName().startsWith("2-4_")) return s;
        }
        throw new AssertionError("2-4シートが生成されていない");
    }

    private void assertCellBlank(Sheet sheet, int rowIndex, int colIndex, String message) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) return; // 行自体が無ければ空欄扱い
        Cell cell = row.getCell(colIndex);
        boolean blank = cell == null || cell.getCellType() == CellType.BLANK
                || (cell.getCellType() == CellType.STRING && cell.getStringCellValue().isEmpty());
        assertTrue(blank, message);
    }

    /** 受入確認1: 左面のみ（指導者0・選手2）を出力し、単独出力の右面クリアが左面の計(R19)を巻き込んで消さないこと */
    @Test
    void exportForm24_soloExport_leftTotalSurvivesRightSideClear() throws Exception {
        Project project = baseProject24(1, "成年男子");
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(List.of(playerParticipant(5001), playerParticipant(5002)));
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            assertEquals(2.0, numericOrNull(sheet, 18, 17), "左面の参加人員計(R19)は指導者0+選手2=2のはず");
        }
    }

    /** 受入確認2: 左右両面それぞれの計が指導者+選手と一致する（指導者のみ・選手のみ・0人の各ケース） */
    @Test
    void exportForm24_pairedExport_bothSidesTotalsMatchCoachPlusPlayerSums() throws Exception {
        Project left = baseProject24(1, "成年男子");   // 指導者2・選手0 => 計2
        Project right = baseProject24(2, "成年男子");  // 指導者0・選手3 => 計3
        when(projectMapper.findById(1)).thenReturn(left);
        when(projectMapper.findById(2)).thenReturn(right);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(summaryMapper.findByProjectId(2)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(List.of(coachParticipant(6001), coachParticipant(6002)));
        when(participantMapper.findByProjectId(2)).thenReturn(List.of(playerParticipant(6101), playerParticipant(6102), playerParticipant(6103)));
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1, 2), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            assertEquals(2.0, numericOrNull(sheet, 18, 17), "左面の計(R19)は指導者2+選手0=2のはず");
            assertEquals(3.0, numericOrNull(sheet, 18, 34), "右面の計(AI19)は指導者0+選手3=3のはず（原本の数式に依存しない）");
        }
    }

    /** 受入確認2の0人ケース: 参加者0人でも計を明示的に0で出力し、空欄のまま原本値が残らないこと */
    @Test
    void exportForm24_zeroParticipants_totalIsExplicitZero() throws Exception {
        Project project = baseProject24(1, "成年男子");
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            assertEquals(0.0, numericOrNull(sheet, 18, 17), "0人でも計は明示的に0のはず（空欄のまま原本値が残ってはいけない）");
        }
    }

    /** 受入確認3: 任意3項目(宿舎名/日程及び内容/事業の成果)がすべてNULLのとき、原本の過去文言でなく空欄になること */
    @Test
    void exportForm24_optionalTextFieldsNull_clearedNotStaleTemplateText() throws Exception {
        Project project = baseProject24(1, "成年男子"); // locationAccommodation/scheduleContent/projectOutcomeは未設定=null
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            assertCellBlank(sheet, 16, 3, "宿舎名(D17)はNULL時に空欄のはず（原本の過去文言が残ってはいけない）");
            assertCellBlank(sheet, 34, 3, "日程及び内容(D35)はNULL時に空欄のはず");
            assertCellBlank(sheet, 40, 3, "事業の成果(D41)はNULL時に空欄のはず");
        }
    }

    /** 受入確認4: summaryが存在しない活動でも、施設等経費5項目と合計が0で、原本の過去年金額が残らないこと */
    @Test
    void exportForm24_summaryNull_facilityCostsDefaultZeroNoStaleAmount() throws Exception {
        Project project = baseProject24(1, "成年男子");
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null); // summary欠損
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            // Cycle 38 Stage2: 新原本は旅行雑費・駐車料の欄が消え、費目が使用料賃借料/報償費/需用費/
            // 役務費/その他の5行(row22-26)へ整理された。計の行も1行上へ詰まっている(旧33→32)。
            for (int row = 22; row <= 26; row++) {
                assertEquals(0.0, numericOrNull(sheet, row, 3),
                        "row" + (row + 1) + "(使用料賃借料〜その他)は0のはず。原本の過去年金額が残ってはいけない");
            }
            assertEquals(0.0, numericOrNull(sheet, 32, 3), "合計(row33)も0のはず");
        }
    }

    /** 受入確認5: 参加人員計はCycle 38 Stage2後も指導者数+選手数と一致すること（旅行雑費欄は新原本で廃止） */
    @Test
    void exportForm24_participantTotal_unaffectedByParticipantTotalFix() throws Exception {
        Project project = baseProject24(1, "成年男子");
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(
                List.of(coachParticipant(7001), playerParticipant(7002), playerParticipant(7003)));
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            assertEquals(3.0, numericOrNull(sheet, 18, 17), "参加人員計(R19)は指導者1+選手2=3のはず");
        }
    }

    // ===== Cycle 37 F-1: 様式2-4「日程及び内容」「事業の成果」(左右両面)を左詰めにする =====

    @Test
    void exportForm24_scheduleAndOutcomeCells_leftAlignedOnBothSides() throws Exception {
        Project left = baseProject24(1, "成年男子");
        left.setScheduleContent("21:15～ 大分選抜との練習試合");
        left.setProjectOutcome("接戦の末に勝利した");
        Project right = baseProject24(2, "成年男子");
        right.setScheduleContent("右面の日程");
        right.setProjectOutcome("右面の成果");
        when(projectMapper.findById(1)).thenReturn(left);
        when(projectMapper.findById(2)).thenReturn(right);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(summaryMapper.findByProjectId(2)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(participantMapper.findByProjectId(2)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1, 2), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            // Cycle 38 Stage2: 新原本は費目が1行減った分、日程及び内容(旧34→33)・事業の成果(旧40→39)の
            // 行が1行ずつ上へ詰まっている。
            assertEquals(HorizontalAlignment.LEFT, cellAt(sheet, 33, 3).getCellStyle().getAlignment(), "D34(日程及び内容・左面)は左詰め");
            assertEquals(HorizontalAlignment.LEFT, cellAt(sheet, 33, 20).getCellStyle().getAlignment(), "U34(日程及び内容・右面)は左詰め");
            assertEquals(HorizontalAlignment.LEFT, cellAt(sheet, 39, 3).getCellStyle().getAlignment(), "D40(事業の成果・左面)は左詰め");
            assertEquals(HorizontalAlignment.LEFT, cellAt(sheet, 39, 20).getCellStyle().getAlignment(), "U40(事業の成果・右面)は左詰め");
        }
    }

    @Test
    void exportForm24_scheduleAndOutcomeCells_otherStyleAttributesUnchanged() throws Exception {
        Project project = baseProject24(1, "成年男子");
        project.setScheduleContent("日程テキスト");
        project.setProjectOutcome("成果テキスト");
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        CellStyle templateD34, templateD40;
        try (java.io.InputStream is = new org.springframework.core.io.ClassPathResource("書類.xlsx").getInputStream();
             Workbook templateWb = WorkbookFactory.create(is)) {
            Sheet templateSheet = templateWb.getSheet(SHEET_24);
            // Cycle 38 Stage2: 新原本は行が1行詰まっている(旧34→33, 旧40→39)。
            templateD34 = cellAt(templateSheet, 33, 3).getCellStyle();
            templateD40 = cellAt(templateSheet, 39, 3).getCellStyle();
            // 事前確認: 原本は左詰めではない(今回の修正対象であることの前提確認)
            assertTrue(templateD34.getAlignment() != HorizontalAlignment.LEFT
                            || templateD40.getAlignment() != HorizontalAlignment.LEFT,
                    "原本は少なくとも一方が左詰め以外のはず(前提確認)");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            assertStylePreservedExceptAlignment(templateD34, cellAt(sheet, 33, 3).getCellStyle(), "D34");
            assertStylePreservedExceptAlignment(templateD40, cellAt(sheet, 39, 3).getCellStyle(), "D40");
        }
    }

    @Test
    void exportForm24_scheduleAndOutcomeNull_clearedNotStaleTemplateText_evenWithAlignmentChange() throws Exception {
        Project project = baseProject24(1, "成年男子"); // scheduleContent/projectOutcome未設定=null
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = firstForm24Sheet(wb);
            // Cycle 38 Stage2: 新原本は行が1行詰まっている(旧34→33, 旧40→39)。
            assertCellBlank(sheet, 33, 3, "日程及び内容がnullなら原本文言が残らず空欄のはず");
            assertCellBlank(sheet, 39, 3, "事業の成果がnullなら原本文言が残らず空欄のはず");
        }
    }

    private Cell cellAt(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        return row == null ? null : row.getCell(colIndex);
    }

    /** 横位置(alignment)以外の罫線4辺・塗り・フォント・表示形式・折返し・縦位置が変わっていないことを確認する */
    private void assertStylePreservedExceptAlignment(CellStyle before, CellStyle after, String label) {
        assertEquals(before.getBorderTop(), after.getBorderTop(), label + ": 上罫線が変わっている");
        assertEquals(before.getBorderBottom(), after.getBorderBottom(), label + ": 下罫線が変わっている");
        assertEquals(before.getBorderLeft(), after.getBorderLeft(), label + ": 左罫線が変わっている");
        assertEquals(before.getBorderRight(), after.getBorderRight(), label + ": 右罫線が変わっている");
        assertEquals(before.getFillPattern(), after.getFillPattern(), label + ": 塗りパターンが変わっている");
        assertEquals(before.getFillForegroundColor(), after.getFillForegroundColor(), label + ": 塗り色が変わっている");
        assertEquals(before.getVerticalAlignment(), after.getVerticalAlignment(), label + ": 縦位置が変わっている");
        assertEquals(before.getWrapText(), after.getWrapText(), label + ": 折返し設定が変わっている");
        assertEquals(before.getDataFormatString(), after.getDataFormatString(), label + ": 表示形式が変わっている");
    }

    // ===== Cycle 37 F-3: 年度末様式(2-2-1)に存在しない費目を、Excel生成前に安全停止する =====

    private Project bt2Project(int id) {
        Project p = new Project();
        p.setId(id);
        p.setName("強化練習");
        p.setBudgetTypeId(2); // トップチーム活用
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.of(2026, 5, 10));
        return p;
    }

    private Project bt3Project(int id) {
        Project p = new Project();
        p.setId(id);
        p.setName("強化練習");
        p.setBudgetTypeId(3); // ふるさと選手活動支援
        p.setTargetCategory("成年男子");
        p.setEventDate(LocalDate.of(2026, 5, 10));
        return p;
    }

    @Test
    void preflightAnnualFormCompatibility_topTeam_travelMiscOnly_reportsTravelMiscLabel() {
        Project p = bt2Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setTravelMiscCost(1000);
        summary.setTravelMiscDays(1);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(List.of(playerParticipant(9001)));

        ExcelExportService.AnnualFormCompatibilityException ex = assertThrows(
                ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));
        assertEquals(1, ex.getIncompatibilities().size());
        assertEquals(List.of("旅行雑費"), ex.getIncompatibilities().get(0).getExcessCostLabels());
    }

    @Test
    void preflightAnnualFormCompatibility_topTeam_parkingOnly_reportsParkingLabel() {
        Project p = bt2Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setParkingCost(500);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());

        ExcelExportService.AnnualFormCompatibilityException ex = assertThrows(
                ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));
        assertEquals(List.of("駐車料金"), ex.getIncompatibilities().get(0).getExcessCostLabels());
    }

    @Test
    void preflightAnnualFormCompatibility_topTeam_travelMiscAndParking_reportsBothLabels() {
        Project p = bt2Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setTravelMiscCost(1000);
        summary.setTravelMiscDays(1);
        summary.setParkingCost(500);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(List.of(playerParticipant(9002)));

        ExcelExportService.AnnualFormCompatibilityException ex = assertThrows(
                ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));
        assertEquals(List.of("旅行雑費", "駐車料金"), ex.getIncompatibilities().get(0).getExcessCostLabels());
    }

    @Test
    void preflightAnnualFormCompatibility_furusato_rentalOnly_reportsRentalLabel() {
        Project p = bt3Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setRentalCost(700);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());

        ExcelExportService.AnnualFormCompatibilityException ex = assertThrows(
                ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));
        assertEquals(List.of("借用料"), ex.getIncompatibilities().get(0).getExcessCostLabels());
    }

    @Test
    void preflightAnnualFormCompatibility_furusato_parkingOnly_reportsParkingLabel() {
        Project p = bt3Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setParkingCost(300);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());

        ExcelExportService.AnnualFormCompatibilityException ex = assertThrows(
                ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));
        assertEquals(List.of("駐車料金"), ex.getIncompatibilities().get(0).getExcessCostLabels());
    }

    @Test
    void preflightAnnualFormCompatibility_furusato_compensationOnly_reportsCompensationLabel() {
        Project p = bt3Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setCompensationCost(200);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());

        ExcelExportService.AnnualFormCompatibilityException ex = assertThrows(
                ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));
        assertEquals(List.of("報償費"), ex.getIncompatibilities().get(0).getExcessCostLabels());
    }

    @Test
    void preflightAnnualFormCompatibility_furusato_rentalParkingCompensation_reportsAllThreeLabels() {
        Project p = bt3Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setRentalCost(100);
        summary.setParkingCost(200);
        summary.setCompensationCost(300);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());

        ExcelExportService.AnnualFormCompatibilityException ex = assertThrows(
                ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));
        assertEquals(List.of("借用料", "駐車料金", "報償費"), ex.getIncompatibilities().get(0).getExcessCostLabels());
    }

    @Test
    void preflightAnnualFormCompatibility_compatibleData_doesNotThrow() {
        Project topTeam = bt2Project(1); // 交通費・宿泊費・需用費・役務費のみ許容費目
        when(projectMapper.findById(1)).thenReturn(topTeam);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setSuppliesCost(1000);
        summary.setServiceCost(500);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());

        assertDoesNotThrow(() -> service.preflightAnnualFormCompatibility(List.of(1)));
    }

    @Test
    void preflightAnnualFormCompatibility_neverCallsAnyMapperUpdateMethod() {
        Project p = bt2Project(1);
        when(projectMapper.findById(1)).thenReturn(p);
        ProjectSummaryExpense summary = new ProjectSummaryExpense();
        summary.setParkingCost(500);
        when(summaryMapper.findByProjectId(1)).thenReturn(summary);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());

        assertThrows(ExcelExportService.AnnualFormCompatibilityException.class,
                () -> service.preflightAnnualFormCompatibility(List.of(1)));

        // 検査は読み取りのみで、DB更新系メソッドは一切呼ばれないこと
        org.mockito.Mockito.verify(projectMapper, org.mockito.Mockito.never()).updateWithVersionCheck(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verify(summaryMapper, org.mockito.Mockito.never()).update(org.mockito.ArgumentMatchers.any());
    }
}
