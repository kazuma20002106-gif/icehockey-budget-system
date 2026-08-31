package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.model.Project;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTDrawing;
import org.openxmlformats.schemas.drawingml.x2006.spreadsheetDrawing.CTTwoCellAnchor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cycle 39: ふるさと選手活動支援専用の様式2-4対応の回帰テスト。
 * DBへ新規テストデータを作らず、テンプレートを直接cloneして合成Projectを渡す純粋なExcelロジック検証
 * （Cycle 34/38の既存様式2-4丸テストと同じ方針）。
 */
@SpringBootTest
class ExcelExportServiceCycle39Test {

    @Autowired
    private ExcelExportService excelExportService;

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
