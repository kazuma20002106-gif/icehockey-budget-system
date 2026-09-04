package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cycle 20: 年度末Excel完全性の回帰テスト。
 * 出力は常にメモリ上（ByteArrayOutputStream）に留め、外部固定パスへは一切書き出さない。
 * DBは読み取りのみで、更新SQLは発行しない（既存のKazumax本物DBを破壊しない）。
 */
@SpringBootTest
class ExcelExportServiceTest {

    @Autowired
    private ExcelExportService excelExportService;

    @Autowired
    private ProjectMapper projectMapper;

    private static final String SHEET_21 = "様式２－１";
    private static final String SHEET_22_OVERVIEW = "様式２－２";
    private static final String SHEET_22 = "様式２－２－１　事業別決算書（選手強化費）";
    private static final String SHEET_22_1_TOP = "様式２－２－１　事業別決算書（トップチーム活用)";
    private static final String SHEET_22_1_FURUSATO = "様式２－２－１　事業別決算書（ふるさと）";
    private static final String SHEET_23 = "様式２－３";
    private static final String SHEET_24 = "様式２－４　事業実施・実績報告書（選手強化費）";

    /**
     * Cycle 34 Take2 P4差し戻し(NG-1)対応: 実運用年度2026を使うと、Docker pilot DBに
     * 実データ（選手強化費の内示額7,000,000円等）が投入され次第、様式2-3のRow26 K等の
     * 期待値と衝突して結果が変わってしまう。テスト自体は「年度末Excelの完全性」を
     * 確認するためのものであり、特定年度に実データが無いことへ依存すべきではないため、
     * 他のテスト・実データと衝突しない固定の隔離年度(9099)を使う。Reiwa表記の期待値も
     * その隔離年度から動的に計算する（西暦-2018）。exportAnnualClosingBookはprojectIds
     * を空リストで呼ぶ読み取り専用の出力であり、DBへの追加・更新・削除は行わない。
     */
    private static final int ISOLATED_FISCAL_YEAR = 9099;

    @Test
    void annualClosingBook_isolatedYear_writesFiscalYearAndClearsForm23Dummies() throws Exception {
        int year = ISOLATED_FISCAL_YEAR;
        double expectedReiwa = year - 2018;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(year, Collections.emptyList(), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            // 要件1: 2-2-1（3シート）の年度が令和表記（隔離年度-2018）であること
            assertEquals(expectedReiwa, numericValue(wb.getSheet(SHEET_22), 1, 7), "SHEET_22 H2 should be Reiwa " + expectedReiwa);
            assertEquals(expectedReiwa, numericValue(wb.getSheet(SHEET_22_1_TOP), 2, 7), "SHEET_22_1_TOP H3 should be Reiwa " + expectedReiwa);
            assertEquals(expectedReiwa, numericValue(wb.getSheet(SHEET_22_1_FURUSATO), 2, 7), "SHEET_22_1_FURUSATO H3 should be Reiwa " + expectedReiwa);

            // 要件2: 様式2-3 上部不可侵エリア（1〜23行目）は手を加えない
            Sheet sheet23 = wb.getSheet(SHEET_23);
            assertNotNull(sheet23, "Sheet 2-3 must exist");
            assertNotNull(sheet23.getRow(3), "Inviolable area (Row 4) should remain intact");

            // 要件2: ③ふるさと（Row33）の原本ダミー値605000/750239が残っていないこと（隔離年度はふるさと0件）
            assertBlankOrZero(sheet23, 32, 10, 605000.0, "K33");
            assertBlankOrZero(sheet23, 32, 19, 750239.0, "T33");
            assertBlankOrZero(sheet23, 32, 28, null, "AC33");

            // 要件2: ①選手強化費セクション（Row25〜28）も、データなし年度なら空/ゼロであること
            // （隔離年度にはbudget_allocations等の実データが存在しないため、他年度の入力状況に左右されない）
            for (int r = 24; r <= 27; r++) {
                assertBlankOrZero(sheet23, r, 10, null, "Row" + (r + 1) + " K");
                assertBlankOrZero(sheet23, r, 19, null, "Row" + (r + 1) + " T");
            }

            // 要件4: 数式評価が失敗せず完了し、いずれのセルにも数式エラーが残っていないこと
            assertNoFormulaErrors(wb);
        }
    }

    /**
     * Cycle 35 P4差し戻し対応: Cycle 33〜34で年度末6シート（様式2-1/2-2/2-2-1×3/2-3）に
     * 一律「横幅1ページ固定・縦無制限」を上書きしていたが、これが原本作成者が調整済みの
     * 印刷設定を破壊し、Kazumax実機で様式2-2が正しく収まらない不具合の原因になっていた。
     * 年度末6シートは書類.xlsxを読み込んだ時点で既に原本そのもの（クローンではない）であるため、
     * 一切の印刷設定上書きを撤廃し、原本の印刷範囲・用紙・向き・scale・fitToPage・fitWidth・
     * fitHeight・autobreaksがそのまま保持されることを、同じクラスパスの書類.xlsxと比較して検証する。
     */
    private static final String[] ANNUAL_BASE_SHEET_NAMES = {
        SHEET_21, SHEET_22_OVERVIEW, SHEET_22, SHEET_22_1_TOP, SHEET_22_1_FURUSATO, SHEET_23
    };

    @Test
    void annualClosingBook_baseSheets_printSettingsMatchOriginalTemplate() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(2026, Collections.emptyList(), out);

        try (Workbook generated = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()));
             Workbook original = loadTemplateWorkbookFresh()) {
            for (String sheetName : ANNUAL_BASE_SHEET_NAMES) {
                assertPrintSettingsMatchOriginal(original, generated, sheetName);
            }
        }
    }

    private void assertPrintSettingsMatchOriginal(Workbook original, Workbook generated, String sheetName) {
        Sheet origSheet = original.getSheet(sheetName);
        Sheet genSheet = generated.getSheet(sheetName);
        assertNotNull(origSheet, sheetName + " must exist in original template");
        assertNotNull(genSheet, sheetName + " must exist in generated annual workbook");

        int origIdx = original.getSheetIndex(origSheet);
        int genIdx = generated.getSheetIndex(genSheet);
        String origPrintArea = original.getPrintArea(origIdx);
        String genPrintArea = generated.getPrintArea(genIdx);
        assertEquals(origPrintArea, genPrintArea, sheetName + " printArea should exactly match the original template (unchanged)");

        PrintSetup origPs = origSheet.getPrintSetup();
        PrintSetup genPs = genSheet.getPrintSetup();
        assertEquals(origPs.getPaperSize(), genPs.getPaperSize(), sheetName + " paperSize should match original template");
        assertEquals(origPs.getLandscape(), genPs.getLandscape(), sheetName + " landscape should match original template");
        assertEquals(origPs.getScale(), genPs.getScale(), sheetName + " scale should match original template (untouched)");
        assertEquals(origSheet.getFitToPage(), genSheet.getFitToPage(), sheetName + " fitToPage should match original template");
        assertEquals(origPs.getFitWidth(), genPs.getFitWidth(), sheetName + " fitWidth should match original template");
        assertEquals(origPs.getFitHeight(), genPs.getFitHeight(), sheetName + " fitHeight should match original template");
        assertEquals(origSheet.getAutobreaks(), genSheet.getAutobreaks(), sheetName + " autobreaks should match original template");
    }

    /**
     * POIのgetFitWidth/getFitHeightはOOXML未指定時に既定値1を返すため、上のPOIレベル比較だけでは
     * 「原本がpageSetUpPr/fitToHeight属性を持たないシートに、生成物が新しい属性を書き込んでいないか」
     * までは判別できない。年度末出力を直接zip展開し、原本と生成後のpageSetup/pageSetUpPr要素の
     * 生XML属性文字列そのものが一致することを、対象6シート全件で確認する。
     */
    @Test
    void annualClosingBook_baseSheets_rawPageSetupXmlUnchangedFromOriginal() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(2026, Collections.emptyList(), out);

        Map<String, String> originalPageSetupBySheetName = extractPageSetupXmlBySheetName(
                new ClassPathResource("書類.xlsx").getInputStream().readAllBytes());
        Map<String, String> generatedPageSetupBySheetName = extractPageSetupXmlBySheetName(out.toByteArray());

        for (String sheetName : ANNUAL_BASE_SHEET_NAMES) {
            String originalXml = originalPageSetupBySheetName.get(sheetName);
            String generatedXml = generatedPageSetupBySheetName.get(sheetName);
            assertNotNull(originalXml, sheetName + " should have a pageSetup element in the original template");
            assertEquals(originalXml, generatedXml,
                    sheetName + " pageSetup(+pageSetUpPr) raw XML should be byte-identical to the original template");
        }
    }

    /** xlsxのバイト列から、シート名 -> (pageSetUpPr + pageSetup) の生XML文字列 のマップを作る */
    private Map<String, String> extractPageSetupXmlBySheetName(byte[] xlsxBytes) throws Exception {
        Map<String, String> sheetNameToRid = new java.util.HashMap<>();
        Map<String, String> ridToTarget = new java.util.HashMap<>();
        Map<String, String> result = new java.util.HashMap<>();

        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(xlsxBytes))) {
            java.util.zip.ZipEntry entry;
            Map<String, byte[]> files = new java.util.HashMap<>();
            while ((entry = zis.getNextEntry()) != null) {
                files.put(entry.getName(), zis.readAllBytes());
            }

            String workbookXml = new String(files.get("xl/workbook.xml"), java.nio.charset.StandardCharsets.UTF_8);
            java.util.regex.Matcher sm = java.util.regex.Pattern
                    .compile("<sheet name=\"([^\"]*)\"[^>]*r:id=\"(rId\\d+)\"[^>]*/>")
                    .matcher(workbookXml);
            while (sm.find()) {
                sheetNameToRid.put(sm.group(1), sm.group(2));
            }

            String relsXml = new String(files.get("xl/_rels/workbook.xml.rels"), java.nio.charset.StandardCharsets.UTF_8);
            java.util.regex.Matcher rm = java.util.regex.Pattern
                    .compile("<Relationship Id=\"(rId\\d+)\"[^>]*Target=\"([^\"]*)\"[^>]*/>")
                    .matcher(relsXml);
            while (rm.find()) {
                ridToTarget.put(rm.group(1), rm.group(2));
            }

            for (Map.Entry<String, String> e : sheetNameToRid.entrySet()) {
                String target = ridToTarget.get(e.getValue());
                if (target == null) continue;
                byte[] sheetBytes = files.get("xl/" + target);
                if (sheetBytes == null) continue;
                String sheetXml = new String(sheetBytes, java.nio.charset.StandardCharsets.UTF_8);
                java.util.regex.Matcher pp = java.util.regex.Pattern.compile("<pageSetUpPr[^/]*/>").matcher(sheetXml);
                java.util.regex.Matcher ps = java.util.regex.Pattern.compile("<pageSetup[^/]*/>").matcher(sheetXml);
                String pageSetUpPr = pp.find() ? pp.group(0) : "";
                // pageSetupのr:id部分（printerSettingsへの参照）は原本/生成物で番号が変わりうるため比較対象から除く
                String pageSetup = ps.find() ? ps.group(0).replaceAll("\\s*r:id=\"rId\\d+\"", "") : "";
                result.put(e.getKey(), pageSetUpPr + "|" + pageSetup);
            }
        }
        return result;
    }

    /**
     * Cycle 33 Hotfix Take2回帰: 2-4=84%・2-5=倍率なし(setScale未呼出、実測でOOXML既定値100)・2-6=92%かつ、
     * いずれもfitToPage=falseが今回のHotfixで変更されていないことを固定する。
     * P4差し戻し(NG-1)対応: 旧版は2-4/2-6しか検査しておらず、2-5の回帰アサーションが
     * 欠落していたため、2-5_シートの検査を追加した。また、対象シートが1件も無いまま
     * 検査ループが黙って素通りしないよう、各様式ごとに検査件数が1件以上であることも確認する。
     * 2-4/2-5/2-6は実際の活動データがないとブックへ生成されないため、実DBデータがある場合だけ検証する
     * （テスト用データをDBへ新規作成しない）。
     * Cycle 43: 2-6の期待値はCycle 33当時の旧原本で実測した89%のまま残っていたが、
     * Cycle 38の新原本移行後は原本・実装とも92%が正であることをDex(P2)が独立確認したため、
     * テスト期待値のみを実際の原本・実装値である92%へ是正する。
     */
    @Test
    void annualClosingBook_form24to26_printSettingsUnchangedByHotfix() throws Exception {
        List<Project> allProjects = projectMapper.findAll();
        // Cycle 36 F-5: pilot DBには複製検知テスト用の非正式名活動（例:「[コピー] 強化練習」）が
        // 意図的に含まれており、年度末ブック生成は様式2-4を含むためNonOfficialProjectNameExceptionで
        // 停止する。本テストの目的は正式名の実データに対する印刷設定回帰確認であるため、正式名のみ対象にする。
        // Cycle 37 F-3: 加えて、トップチーム活用/ふるさとの年度末様式に書き込む欄がない費目
        // （旅行雑費・駐車料金・借用料・報償費）が実際に入力されている実データも
        // AnnualFormCompatibilityExceptionで安全停止する対象のため、同様に除外する。
        List<Integer> projectIds = allProjects.stream()
                .filter(ExcelExportServiceTest::isOfficialProjectName)
                .map(Project::getId)
                .filter(id -> isAnnualFormCompatible(excelExportService, id))
                .collect(Collectors.toList());
        if (projectIds.isEmpty()) {
            return; // ローカル環境にデータが無い場合はスキップ（DBを書き換えない）
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(2026, projectIds, out);

        int checked24 = 0, checked25 = 0, checked26 = 0;
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            for (Sheet sheet : wb) {
                String name = sheet.getSheetName();
                if (name.startsWith("2-4_")) {
                    assertEquals((short) 84, sheet.getPrintSetup().getScale(), name + " scale should remain 84");
                    assertFalse(sheet.getFitToPage(), name + " should keep fitToPage=false (Cycle32, unchanged by Hotfix)");
                    checked24++;
                } else if (name.startsWith("2-5_")) {
                    // 2-5はsetScaleを一切呼ばない設計（原本どおり指定しない）。POIのPrintSetup#getScale()は
                    // 未設定時にOOXML既定値の100（%）を返す（fitToWidth/fitToHeightの既定値1とは異なる）。
                    // 実測で確認済み: P4差し戻し文書は期待値を「0」としていたが、実際のDocker/実DB出力では
                    // 一貫して100が返ってきたため、既定値の実挙動に合わせて100を期待値とする。
                    assertEquals((short) 100, sheet.getPrintSetup().getScale(), name + " scale should remain unset (OOXML default 100), no new scale added");
                    assertFalse(sheet.getFitToPage(), name + " should keep fitToPage=false (Cycle32, unchanged by Hotfix)");
                    checked25++;
                } else if (name.startsWith("2-6_")) {
                    assertEquals((short) 92, sheet.getPrintSetup().getScale(), name + " scale should remain 92 (Cycle 43: aligned to new template's actual value)");
                    assertFalse(sheet.getFitToPage(), name + " should keep fitToPage=false (Cycle32, unchanged by Hotfix)");
                    checked26++;
                }
            }
        }
        assertTrue(checked24 >= 1, "少なくとも1件の2-4_シートを検査したこと");
        assertTrue(checked25 >= 1, "少なくとも1件の2-5_シートを検査したこと");
        assertTrue(checked26 >= 1, "少なくとも1件の2-6_シートを検査したこと");
    }

    @Test
    void annualClosingBook_realData_hasNoFormulaErrorsAndPreservesLegitimateValues() throws Exception {
        List<Project> allProjects = projectMapper.findAll();
        // Cycle 36 F-5 / Cycle 37 F-3: 非正式名、および年度末様式に欄がない費目を含む実データは
        // 専用例外で安全停止する対象のため、正式名かつ費目適合の実データだけを対象に回帰確認を続行する。
        List<Integer> projectIds = allProjects.stream()
                .filter(ExcelExportServiceTest::isOfficialProjectName)
                .map(Project::getId)
                .filter(id -> isAnnualFormCompatible(excelExportService, id))
                .collect(Collectors.toList());
        if (projectIds.isEmpty()) {
            return; // ローカル環境にデータが無い場合はスキップ（DBを書き換えない）
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(2026, projectIds, out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            // 要件4: 実データを含めても数式エラー文字列が0件であること
            assertNoFormulaErrors(wb);

            // 要件3: 様式2-5/2-6シートについて、参加者がいない空きスロットの主要列に
            // 原本ダミー値(936)が残っていないことを全シート走査で確認する。
            // 正当なDB由来の936は書込列の値として現れうるため、ここでは「空きスロット」だけを対象にする。
            for (Sheet sheet : wb) {
                String name = sheet.getSheetName();
                if (name.startsWith("2-6_")) {
                    assertNoDummyInEmptySlots26(sheet);
                }
            }
        }
    }

    private void assertNoDummyInEmptySlots26(Sheet sheet) {
        // populate26: startRow=9, block=3, maxSlots=10。「氏名」列(col2)が空文字/blankの3行ブロックだけを
        // 空きスロットとみなし、その中の主要列(2,9,19,23,27,31)に値が残っていないことを確認する。
        final int startRow = 9, block = 3, maxSlots = 10;
        for (int i = 0; i < maxSlots; i++) {
            int r = startRow + (i * block);
            Row row = sheet.getRow(r);
            if (row == null) continue;
            Cell nameCell = row.getCell(2);
            boolean nameBlank = nameCell == null || nameCell.getCellType() == CellType.BLANK
                    || (nameCell.getCellType() == CellType.STRING && nameCell.getStringCellValue().isEmpty());
            if (!nameBlank) continue; // 参加者ありスロットは対象外

            for (int c : new int[]{9, 19, 23, 27, 31}) {
                for (int rr = r; rr <= r + 2; rr++) {
                    Row targetRow = sheet.getRow(rr);
                    if (targetRow == null) continue;
                    Cell cell = targetRow.getCell(c);
                    if (cell == null) continue;
                    assertTrue(cell.getCellType() == CellType.BLANK
                            || (cell.getCellType() == CellType.STRING && cell.getStringCellValue().isEmpty())
                            || (cell.getCellType() == CellType.NUMERIC && cell.getNumericCellValue() == 0.0),
                            sheet.getSheetName() + " row" + (rr + 1) + " col" + c
                                    + " should be blank in an unused slot, but was: " + cellDebugString(cell));
                }
            }
        }
    }

    private void assertNoFormulaErrors(Workbook wb) {
        for (Sheet sheet : wb) {
            for (Row row : sheet) {
                for (Cell cell : row) {
                    assertNotEquals(CellType.ERROR, cell.getCellType(),
                            sheet.getSheetName() + " " + cell.getAddress() + " has a formula error");
                    if (cell.getCellType() == CellType.FORMULA) {
                        assertNotEquals(CellType.ERROR, cell.getCachedFormulaResultType(),
                                sheet.getSheetName() + " " + cell.getAddress() + " formula cached result is an error");
                    }
                }
            }
        }
    }

    private void assertBlankOrZero(Sheet sheet, int rowIndex, int colIndex, Double forbiddenValue, String label) {
        Row row = sheet.getRow(rowIndex);
        Cell cell = (row == null) ? null : row.getCell(colIndex);
        boolean blankOrZero = cell == null || cell.getCellType() == CellType.BLANK
                || (cell.getCellType() == CellType.NUMERIC && cell.getNumericCellValue() == 0.0);
        assertTrue(blankOrZero, label + " should be blank or zero, but was: " + cellDebugString(cell));
        if (forbiddenValue != null && cell != null && cell.getCellType() == CellType.NUMERIC) {
            assertNotEquals(forbiddenValue, cell.getNumericCellValue(), label + " must not retain the template dummy value");
        }
    }

    private String cellDebugString(Cell cell) {
        if (cell == null) return "null";
        switch (cell.getCellType()) {
            case NUMERIC: return String.valueOf(cell.getNumericCellValue());
            case STRING: return "\"" + cell.getStringCellValue() + "\"";
            default: return cell.getCellType().toString();
        }
    }

    private Double numericValue(Sheet sheet, int rowIndex, int colIndex) {
        if (sheet == null) return null;
        Row row = sheet.getRow(rowIndex);
        if (row == null) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null || cell.getCellType() != CellType.NUMERIC) return null;
        return cell.getNumericCellValue();
    }

    // ===== Cycle 34 F-3: 様式2-4テンプレートの12丸移植 回帰テスト =====
    //
    // 費用書類.xlsx(参照元)のdrawing1.xml丸12個を書類.xlsxへ機械的に移植した後、
    // 「活動名2種(強化練習/遠征試合) × 種別4種(成年男子/女子/少年男子/女子)」の全8組合せについて、
    // 左右それぞれ選択された1面には丸がちょうど2個(活動名1個+種別1個)、
    // 未使用の反対面には丸が0個、印刷範囲外(pruneStrayEllipses24の対象範囲)にも丸が0個であることを検証する。
    // DBへ新規テストデータを作らず、テンプレートを直接cloneして合成Projectを渡す純粋なExcelロジック検証。

    private static final String[] FORM24_PROJECT_NAMES = {"強化練習", "遠征試合"};
    private static final String[] FORM24_CATEGORIES = {"成年男子", "成年女子", "少年男子", "少年女子"};

    /**
     * Cycle 38 Stage2 Take2: Kazumaxが丸を追加した最新の公式原本
     * （①宮崎国スポ強化戦略プロジェクト.xlsx、2026-08-31保存）から選択丸12個を実測・移植した。
     * 「活動名2種(強化練習/遠征試合) × 種別4種(成年男子/女子/少年男子/女子) × 左右2面」の
     * 全16組合せについて、左右それぞれ選択された1面には丸がちょうど2個(活動名1個+種別1個)、
     * 未使用の反対面には丸が0個であることを検証する。
     * DBへ新規テストデータを作らず、テンプレートを直接cloneして合成Projectを渡す純粋なExcelロジック検証。
     */
    @Test
    void form24Template_allNameCategoryCombinations_selectExactlyOneEllipsePerSelectedSide() throws Exception {
        int[] sides = {0, 17}; // 0=左面, 17=右面
        for (int selectedSide : sides) {
            int otherSide = (selectedSide == 0) ? 17 : 0;
            for (String name : FORM24_PROJECT_NAMES) {
                for (String category : FORM24_CATEGORIES) {
                    Project p = new Project();
                    p.setName(name);
                    p.setTargetCategory(category);

                    try (Workbook wb = loadTemplateWorkbookFresh()) {
                        int templateIndex = wb.getSheetIndex(SHEET_24);
                        assertTrue(templateIndex >= 0, "テンプレートに" + SHEET_24 + "が存在すること");
                        Sheet newSheet = wb.cloneSheet(templateIndex);

                        invokePruneSide(newSheet, selectedSide, p);     // 選択面: 選択あり
                        invokePruneSide(newSheet, otherSide, null);     // 反対面: 選択なし（未使用）
                        invokePruneStray(newSheet);

                        List<int[]> ellipses = collectEllipseFromColRow(newSheet);
                        List<int[]> selectedEllipses = filterByColRange(ellipses, selectedSide + 4, selectedSide + 17);
                        List<int[]> otherEllipses = filterByColRange(ellipses, otherSide + 4, otherSide + 17);
                        List<int[]> strayEllipses = filterStray(ellipses);

                        String ctx = "side=" + selectedSide + ", name=" + name + ", category=" + category;
                        assertEquals(2, selectedEllipses.size(), "選択された面(" + ctx + ")は丸ちょうど2個のはず");
                        assertEquals(0, otherEllipses.size(), "未使用の反対面(" + ctx + ")は丸0個のはず");
                        assertEquals(0, strayEllipses.size(), "印刷範囲外(" + ctx + ")には丸が残らないはず");

                        Set<String> labels = new HashSet<>();
                        for (int[] cr : selectedEllipses) {
                            String label = invokeClassify(cr[1], cr[0] - selectedSide);
                            assertNotNull(label, "選択面の丸(" + ctx + ")はclassifyTemplateEllipse24の6分類のいずれかに一致するはず: col=" + cr[0] + " row=" + cr[1]);
                            labels.add(label);
                        }
                        assertEquals(new HashSet<>(List.of("PROJECT:" + name, "CATEGORY:" + category)), labels,
                                "選択面(" + ctx + ")に残る丸は選択された活動名1個・種別1個ちょうどのはず");
                    }
                }
            }
        }
    }

    private Workbook loadTemplateWorkbookFresh() throws Exception {
        ClassPathResource resource = new ClassPathResource("書類.xlsx");
        try (InputStream is = resource.getInputStream()) {
            return WorkbookFactory.create(is);
        }
    }

    private void invokePruneSide(Sheet sheet, int colOffset, Project project) throws Exception {
        Method m = ExcelExportService.class.getDeclaredMethod("pruneTemplateEllipses24Side", Sheet.class, int.class, Project.class);
        m.setAccessible(true);
        m.invoke(excelExportService, sheet, colOffset, project);
    }

    private void invokePruneStray(Sheet sheet) throws Exception {
        Method m = ExcelExportService.class.getDeclaredMethod("pruneStrayEllipses24", Sheet.class);
        m.setAccessible(true);
        m.invoke(excelExportService, sheet);
    }

    private String invokeClassify(int row1, int localCol) throws Exception {
        Method m = ExcelExportService.class.getDeclaredMethod("classifyTemplateEllipse24", int.class, int.class);
        m.setAccessible(true);
        return (String) m.invoke(excelExportService, row1, localCol);
    }

    /** シート上のドローイングから、楕円(prstGeom=ellipse)図形の from(col,row) を全件収集する */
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

    /**
     * pruneStrayEllipses24の対象範囲(col37-39, row10-17)に加え、Cycle 41で原本と照合し
     * テンプレートから直接除去したcol=38,row=6/8の4個も含めてcol37-39・row6-17全体を検査する
     * （Cycle 41 P2指示: 既存16組合せテストの余剰図形検査範囲をrow=6〜17へ拡張）。
     */
    private List<int[]> filterStray(List<int[]> ellipses) {
        List<int[]> out = new ArrayList<>();
        for (int[] cr : ellipses) {
            if (cr[0] >= 37 && cr[0] <= 39 && cr[1] >= 6 && cr[1] <= 17) out.add(cr);
        }
        return out;
    }

    // ===== Cycle 41: 選手強化費様式2-4 原本一致是正 回帰テスト =====
    //
    // Cycle 40後の厳重監査(P4 NG)で発見された2件を是正した結果を検証する。
    // (1) D11/U11の改行喪失・「□」混入 (2) drawing1.xmlのcol=38,row=6/8の余剰楕円4個。
    // 原本(②【報告様式】R7-宮崎国スポ強化戦略プロジェクト補助金 (1).xlsx)実測値を固定期待値とする。

    private static final String FORM24_PARTICIPANT_HEADER_TEXT =
            "成年男子　　・　　成年女子\n\n少年男子　　・　　少年女子";

    @Test
    void form24Template_participantHeaderText_matchesOriginalNoBoxCharacter() throws Exception {
        try (Workbook wb = loadTemplateWorkbookFresh()) {
            Sheet sheet = wb.getSheet(SHEET_24);
            assertNotNull(sheet, SHEET_24 + "が存在すること");

            org.apache.poi.ss.usermodel.Cell d11 = sheet.getRow(10).getCell(3); // D11 (0-idx row10,col3)
            org.apache.poi.ss.usermodel.Cell u11 = sheet.getRow(10).getCell(20); // U11 (0-idx row10,col20)

            assertEquals(FORM24_PARTICIPANT_HEADER_TEXT, d11.getStringCellValue(),
                    "D11は原本どおりの2箇所改行文字列で、□を含まないはず");
            assertEquals(FORM24_PARTICIPANT_HEADER_TEXT, u11.getStringCellValue(),
                    "U11は原本どおりの2箇所改行文字列で、□を含まないはず");
            assertFalse(d11.getStringCellValue().contains("□"), "D11に□(U+25A1)が残っていないはず");
            assertFalse(u11.getStringCellValue().contains("□"), "U11に□(U+25A1)が残っていないはず");

            // 結合範囲D11:T13 / U11:AK13が維持されていること(Cycle40後厳重監査P2指示: 結合範囲は変更しない)
            boolean foundD = false, foundU = false;
            for (org.apache.poi.ss.util.CellRangeAddress range : sheet.getMergedRegions()) {
                if (range.getFirstRow() == 10 && range.getLastRow() == 12 && range.getFirstColumn() == 3 && range.getLastColumn() == 19) foundD = true;
                if (range.getFirstRow() == 10 && range.getLastRow() == 12 && range.getFirstColumn() == 20 && range.getLastColumn() == 36) foundU = true;
            }
            assertTrue(foundD, "D11:T13の結合範囲が維持されているはず");
            assertTrue(foundU, "U11:AK13の結合範囲が維持されているはず");
        }
    }

    @Test
    void form24Template_strayEllipses_col38Row6And8AreAbsent() throws Exception {
        try (Workbook wb = loadTemplateWorkbookFresh()) {
            Sheet sheet = wb.getSheet(SHEET_24);
            List<int[]> ellipses = collectEllipseFromColRow(sheet);
            for (int[] cr : ellipses) {
                assertFalse(cr[0] == 38 && cr[1] == 6, "col=38,row=6の余剰楕円は除去済みのはず");
                assertFalse(cr[0] == 38 && cr[1] == 8, "col=38,row=8の余剰楕円は除去済みのはず");
            }
            // 既存のprune対象(row10-17)の余剰8個は無変更で残っているはず（このメソッドはprune前のテンプレート原本を見る）
            long row1017Count = ellipses.stream().filter(cr -> cr[0] == 38 && cr[1] >= 10 && cr[1] <= 17).count();
            assertEquals(8, row1017Count, "row10-17の既存余剰楕円8個(prune対象)は今回の修正で変更していないはず");
        }
    }

    // ===== Cycle 34 Take3: 様式2-2/2-3 補助列(AL:AR)非表示化 回帰テスト =====
    //
    // Kazumax実機確認で、Take2までのAM:AP(38-41)限定の非表示化では、AL見出し・AQ行計・AR総計
    // （753,459等）が様式2-2に残ったまま見えることが判明。範囲をAL:AR(0-based 37-43)へ拡張し、
    // 様式2-3にも同じ非表示処理を適用する。削除ではなく非表示のみで、値・数式・印刷範囲・
    // 主要金額セルは変更しないことも合わせて確認する。

    @Test
    void annualClosingBook_form22Overview_auxiliaryColumnsHiddenNotCleared() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(2026, Collections.emptyList(), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheet(SHEET_22_OVERVIEW);
            assertNotNull(sheet, SHEET_22_OVERVIEW + " must exist");

            // AL(37)〜AR(43)は非表示、A〜AK(0-36)・AS以降(44+)は非表示にしない
            for (int col = 37; col <= 43; col++) {
                assertTrue(sheet.isColumnHidden(col), "col" + col + "(AL-AR)は非表示のはず");
            }
            for (int col = 0; col <= 36; col++) {
                assertFalse(sheet.isColumnHidden(col), "col" + col + "(A-AK)は非表示にしないはず");
            }

            // 印刷範囲はA1:AK38のまま（Cycle 35で一律setPrintAreaの上書きを撤廃したため、
            // 原本テンプレートどおり絶対参照$付きの表記($A$1:$AK$38)で返る。範囲としての
            // 同一性だけを見るため、比較前に$記号を取り除く。Cycle 38 Stage2で新原本に差し替えた
            // ため、旧A1:AK42から新原本の実際の印刷範囲A1:AK38へ更新した）
            int idx = wb.getSheetIndex(sheet);
            String printArea = wb.getPrintArea(idx);
            assertTrue(printArea != null && printArea.replace("$", "").endsWith("!A1:AK38"),
                    "printAreaはA1:AK38のままのはず。実際: " + printArea);

            // 主要金額セル(J7:J9)は既存どおり存在し、非表示化の影響を受けない
            for (int row = 6; row <= 8; row++) {
                Row r = sheet.getRow(row);
                assertNotNull(r, "row" + (row + 1) + "が存在すること");
            }
        }
    }

    @Test
    void annualClosingBook_form23_auxiliaryColumnsHiddenNotCleared() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        excelExportService.exportAnnualClosingBook(2026, Collections.emptyList(), out);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheet(SHEET_23);
            assertNotNull(sheet, SHEET_23 + " must exist");

            // AL(37)〜AR(43)は非表示、A〜AK(0-36)は非表示にしない
            for (int col = 37; col <= 43; col++) {
                assertTrue(sheet.isColumnHidden(col), "col" + col + "(AL-AR)は非表示のはず");
            }
            for (int col = 0; col <= 36; col++) {
                assertFalse(sheet.isColumnHidden(col), "col" + col + "(A-AK)は非表示にしないはず");
            }

            // 印刷範囲はA1:AK35のまま（原本どおり絶対参照$付き表記になるため$を除いて比較）
            int idx = wb.getSheetIndex(sheet);
            String printArea = wb.getPrintArea(idx);
            assertTrue(printArea != null && printArea.replace("$", "").endsWith("!A1:AK35"),
                    "printAreaはA1:AK35のままのはず。実際: " + printArea);
        }
    }

    // Cycle 38 Stage2: 旧原本(111シート、実際の過去決算値が残っていた提出済みファイル由来)固有の
    // 残存データ(AN20/AR35/AM19等)を「非表示化のみでクリアしない」ことを確認するテストは、
    // 新原本(①宮崎国スポ強化戦略プロジェクト.xlsx)が値の入っていない清潔な公式マスターであり
    // 該当の残存データが存在しないため、前提が成立しなくなった。列の非表示化(37〜43列)自体は
    // annualClosingBook_form22Overview_auxiliaryColumnsHiddenNotCleared /
    // annualClosingBook_form23_auxiliaryColumnsHiddenNotCleared で引き続き検証している。

    /** Cycle 36 F-5: 様式2-4を含む生成の前提となる正式活動名（強化練習/遠征試合）判定 */
    private static boolean isOfficialProjectName(Project p) {
        String name = p.getName();
        return "強化練習".equals(name) || "遠征試合".equals(name);
    }

    /**
     * Cycle 37 F-3: 年度末様式2-2-1に書き込む欄がない費目（トップチーム活用の旅行雑費・駐車料金、
     * ふるさとの借用料・駐車料金・報償費）が実際に入力されている活動を除外するため、
     * ExcelExportService本体のpreflightAnnualFormCompatibility()をそのまま1件ずつ呼んで判定する
     * （ルールをテスト側で重複定義しない）。
     */
    private static boolean isAnnualFormCompatible(ExcelExportService service, int projectId) {
        try {
            service.preflightAnnualFormCompatibility(List.of(projectId));
            return true;
        } catch (ExcelExportService.AnnualFormCompatibilityException e) {
            return false;
        }
    }
}
