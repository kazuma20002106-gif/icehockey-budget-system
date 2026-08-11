package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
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

    @BeforeEach
    void setUp() {
        service = new ExcelExportService();
        projectMapper = mock(ProjectMapper.class);
        summaryMapper = mock(ProjectSummaryExpenseMapper.class);
        participantMapper = mock(ProjectParticipantMapper.class);
        expenseMapper = mock(ExpenseMapper.class);
        userSettingService = mock(UserSettingService.class);
        ReflectionTestUtils.setField(service, "projectMapper", projectMapper);
        ReflectionTestUtils.setField(service, "summaryMapper", summaryMapper);
        ReflectionTestUtils.setField(service, "participantMapper", participantMapper);
        ReflectionTestUtils.setField(service, "expenseMapper", expenseMapper);
        ReflectionTestUtils.setField(service, "userSettingService", userSettingService);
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

    // ===== 様式2-4 宿泊費内訳: 割り切れる場合は表示、割り切れない場合は3セル空欄 =====

    private static final String SHEET_24 = "様式２－４①②事業実施・実績報告書（選手強化費）";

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
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertTrue(wb.getPrintArea(0).endsWith("!A1:AK47") || wb.getPrintArea(0).equals("A1:AK47"),
                    "printArea=" + wb.getPrintArea(0));
            assertEquals(PrintSetup.A4_PAPERSIZE, sheet.getPrintSetup().getPaperSize());
            assertTrue(!sheet.getPrintSetup().getLandscape(), "2-4は縦向き");
            assertEquals((short) 84, sheet.getPrintSetup().getScale());
            assertTrue(!sheet.getFitToPage(), "2-4はfitToPage=false");
        }
    }

    // ===== 様式2-4テンプレート外側(AL〜AN列・11〜18行)の未使用楕円削除 =====

    @Test
    void exportForm24_strayEllipsesOutsidePrintAreaAreRemoved() throws Exception {
        // 原本テンプレートを直接読み、対象範囲(col37-39,row10-17)の楕円ベースライン数を数える
        int baselineCount;
        try (java.io.InputStream is = new org.springframework.core.io.ClassPathResource("書類.xlsx").getInputStream();
             Workbook wb = WorkbookFactory.create(is)) {
            Sheet templateSheet = wb.getSheet(SHEET_24);
            baselineCount = countStrayEllipseCandidates(templateSheet);
        }
        assertTrue(baselineCount > 0 && baselineCount <= 8,
                "原本の想定範囲に1〜8個の未使用楕円があるはず。実測=" + baselineCount);

        Project project = new Project();
        project.setId(1);
        project.setBudgetTypeId(1);
        project.setTargetCategory("成年男子");
        project.setEventDate(LocalDate.of(2026, 5, 10));
        when(projectMapper.findById(1)).thenReturn(project);
        when(summaryMapper.findByProjectId(1)).thenReturn(null);
        when(participantMapper.findByProjectId(1)).thenReturn(new ArrayList<>());
        when(userSettingService.getActiveUser()).thenReturn(null);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        service.exportForm24(List.of(1), out);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertEquals(0, countStrayEllipseCandidates(sheet),
                    "出力後は印刷範囲外の未使用楕円が0個であること");
        }
    }

    /** col37-39・row10-17にあるellipse図形の個数を数える（サービス側のprivateロジックとは独立した検証用実装） */
    private int countStrayEllipseCandidates(Sheet sheet) {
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
            if (col1 < 37 || col1 > 39) continue;
            if (row1 < 10 || row1 > 17) continue;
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
}
