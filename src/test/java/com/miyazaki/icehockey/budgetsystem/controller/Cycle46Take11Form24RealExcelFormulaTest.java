package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take10差し戻し T1/T6: これまでのCycle46テストはService層呼び出しまたはDBの値の
 * 検証に留まり、「実HTTPで入力→実HTTPで出力→実際に生成されたxlsxの数式評価後の値」を
 * 独立計算と突き合わせた検証がなかった。本テストは、実HTTPで活動を保存（自家用車・距離540km・
 * 交通費9720円・有料道路代往路4000円/復路3500円）し、実HTTPで様式2-4をダウンロードし、
 * Apache POIで実際にブックを開いてFormulaEvaluatorで数式を再評価した上で、交通費欄
 * （燃料代+有料道路代の合算、ExcelExportService#totalTransportCost）のセル値が
 * 9720+4000+3500=17220円という独立計算と一致することを検証する。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class Cycle46Take11Form24RealExcelFormulaTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void realHttpSave_thenRealHttpForm24Export_cellValue_matchesIndependentCalculation() throws Exception {
        // 1. 実HTTPで活動を保存する（公式活動名「強化練習」区分1、自家用車参加者1名、
        //    距離540km・交通費9720円(540*18円)、有料道路代2件(往路4000円/復路3500円)）。
        MultiValueMap<String, String> saveForm = new LinkedMultiValueMap<>();
        saveForm.add("project.name", "強化練習");
        saveForm.add("project.budgetTypeId", "1");
        saveForm.add("project.targetCategory", "成年男子");
        saveForm.add("project.eventDate", LocalDate.now().toString());
        saveForm.add("project.locationVenue", "T1検証会場");
        saveForm.add("project.locationAccommodation", "宿泊なし");
        saveForm.add("transportRate", "18");
        saveForm.add("participants[0].memberName", "T1検証選手");
        saveForm.add("participants[0].memberRole", "選手");
        saveForm.add("participants[0].memberAge", "20");
        saveForm.add("expenses[0].transportMethod", "自家用車");
        saveForm.add("expenses[0].transportRoute", "宮崎-検証地");
        saveForm.add("expenses[0].transportDistanceKm", "540");
        saveForm.add("expenses[0].transportCost", "9720");
        saveForm.add("expenses[0].accommodationCost", "0");
        saveForm.add("expenses[0].miscellaneousCost", "0");
        saveForm.add("expenses[0].tolls[0].directionLabel", "往路");
        saveForm.add("expenses[0].tolls[0].routeLabel", "宮崎IC～検証IC");
        saveForm.add("expenses[0].tolls[0].amount", "4000");
        saveForm.add("expenses[0].tolls[0].sortOrder", "1");
        saveForm.add("expenses[0].tolls[1].directionLabel", "復路");
        saveForm.add("expenses[0].tolls[1].routeLabel", "検証IC～宮崎IC");
        saveForm.add("expenses[0].tolls[1].amount", "3500");
        saveForm.add("expenses[0].tolls[1].sortOrder", "2");
        saveForm.add("baselineParticipantIds", "");
        saveForm.add("deletedParticipantIds", "");
        saveForm.add("deletedTollIds", "");

        HttpHeaders formHeaders = new HttpHeaders();
        formHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        ResponseEntity<String> saveResponse = restTemplate.postForEntity(
                "http://localhost:" + port + "/activity/save",
                new HttpEntity<>(saveForm, formHeaders), String.class);
        // TestRestTemplateは既定でredirectを自動追従するため、最終応答は一覧画面(200)になる。
        // 保存失敗時は一覧へ遷移せず、同じ入力フォーム上にalert-dangerでエラーが表示されるため、
        // それが含まれていないことで実際に保存が成功したことを確認する。
        assertEquals(HttpStatus.OK, saveResponse.getStatusCode());
        assertFalse(saveResponse.getBody() != null && saveResponse.getBody().contains("alert-danger"),
                "実HTTP保存はエラーなく成功しなければならない: " + saveResponse.getBody());

        Integer projectId = runInNewTransaction(() ->
                projectMapper.findAll().stream()
                        .filter(p -> "T1検証会場".equals(p.getLocationVenue()))
                        .map(p -> p.getId())
                        .findFirst().orElse(null));
        assertNotNull(projectId, "保存した活動が実DBに見つからなければならない");

        try {
            // 2. 実HTTPで様式2-4をダウンロードする。
            MultiValueMap<String, String> exportForm = new LinkedMultiValueMap<>();
            exportForm.add("exportType", "2-4");
            exportForm.add("projectIds", String.valueOf(projectId));
            HttpHeaders exportHeaders = new HttpHeaders();
            exportHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<byte[]> exportResponse = restTemplate.exchange(
                    "http://localhost:" + port + "/export/download",
                    HttpMethod.POST, new HttpEntity<>(exportForm, exportHeaders), byte[].class);

            assertEquals(HttpStatus.OK, exportResponse.getStatusCode(),
                    "実HTTPでの様式2-4ダウンロードは成功しなければならない");
            byte[] xlsxBytes = exportResponse.getBody();
            assertNotNull(xlsxBytes);
            assertTrue(xlsxBytes.length > 0, "安全停止していれば出力は空のはずだが、正常系のため中身がなければならない");

            // 3. 実際に生成されたxlsxをApache POIで開き、数式を再評価してセル値を確認する。
            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
                evaluator.evaluateAll();

                Sheet form24Sheet = null;
                for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                    String name = workbook.getSheetName(i);
                    if (name.startsWith("2-4_")) {
                        form24Sheet = workbook.getSheetAt(i);
                        break;
                    }
                }
                assertNotNull(form24Sheet, "様式2-4のシートが生成されていなければならない");

                // ExcelExportService#populate24Side: writeSafeNumeric(sheet, 20, 3, transportSum)
                // 0-indexed row20/col3 = Excel上の D21セル。
                Row row = form24Sheet.getRow(20);
                assertNotNull(row, "交通費行(Excel D21相当)が存在しなければならない");
                Cell transportCell = row.getCell(3);
                assertNotNull(transportCell, "交通費セルが存在しなければならない");

                double actual = transportCell.getNumericCellValue();
                double expected = 9720 + 4000 + 3500; // transportCost + toll(往路) + toll(復路)
                assertEquals(expected, actual, 0.001,
                        "実際に生成されたxlsxの交通費セル(D21相当)は、独立計算(9720+4000+3500=17220)と一致しなければならない");
            }
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(projectId);
                return null;
            });
        }
    }

    /**
     * Dex(P4) Take11差し戻し T1/T6: 様式2-4だけでなく様式2-2（legacy単独出力、
     * ExcelExportService#exportForm22Summary→populate22Summary）でも、実HTTP保存→実HTTP出力→
     * 実際のxlsxの値が独立計算(9720+4000+3500=17220円)と一致することを検証する。
     * populate22Summaryは数式ではなく合算済み数値を直接writeSafeNumericで書き込むため、
     * FormulaEvaluatorは不要だが、他テストと同じ実HTTP経路を踏襲するため呼び出しておく。
     */
    @Test
    void realHttpSave_thenRealHttpForm22Export_cellValue_matchesIndependentCalculation() throws Exception {
        MultiValueMap<String, String> saveForm = new LinkedMultiValueMap<>();
        saveForm.add("project.name", "強化練習");
        saveForm.add("project.budgetTypeId", "1");
        saveForm.add("project.targetCategory", "成年男子");
        saveForm.add("project.eventDate", LocalDate.now().toString());
        saveForm.add("project.locationVenue", "T6_2-2検証会場");
        saveForm.add("project.locationAccommodation", "宿泊なし");
        saveForm.add("transportRate", "18");
        saveForm.add("participants[0].memberName", "T6_2-2検証選手");
        saveForm.add("participants[0].memberRole", "選手");
        saveForm.add("participants[0].memberAge", "20");
        saveForm.add("expenses[0].transportMethod", "自家用車");
        saveForm.add("expenses[0].transportRoute", "宮崎-検証地");
        saveForm.add("expenses[0].transportDistanceKm", "540");
        saveForm.add("expenses[0].transportCost", "9720");
        saveForm.add("expenses[0].accommodationCost", "0");
        saveForm.add("expenses[0].miscellaneousCost", "0");
        saveForm.add("expenses[0].tolls[0].directionLabel", "往路");
        saveForm.add("expenses[0].tolls[0].routeLabel", "宮崎IC～検証IC");
        saveForm.add("expenses[0].tolls[0].amount", "4000");
        saveForm.add("expenses[0].tolls[0].sortOrder", "1");
        saveForm.add("expenses[0].tolls[1].directionLabel", "復路");
        saveForm.add("expenses[0].tolls[1].routeLabel", "検証IC～宮崎IC");
        saveForm.add("expenses[0].tolls[1].amount", "3500");
        saveForm.add("expenses[0].tolls[1].sortOrder", "2");
        saveForm.add("baselineParticipantIds", "");
        saveForm.add("deletedParticipantIds", "");
        saveForm.add("deletedTollIds", "");

        HttpHeaders formHeaders = new HttpHeaders();
        formHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        ResponseEntity<String> saveResponse = restTemplate.postForEntity(
                "http://localhost:" + port + "/activity/save",
                new HttpEntity<>(saveForm, formHeaders), String.class);
        assertEquals(HttpStatus.OK, saveResponse.getStatusCode());
        assertFalse(saveResponse.getBody() != null && saveResponse.getBody().contains("alert-danger"),
                "実HTTP保存はエラーなく成功しなければならない: " + saveResponse.getBody());

        Integer projectId = runInNewTransaction(() ->
                projectMapper.findAll().stream()
                        .filter(p -> "T6_2-2検証会場".equals(p.getLocationVenue()))
                        .map(p -> p.getId())
                        .findFirst().orElse(null));
        assertNotNull(projectId, "保存した活動が実DBに見つからなければならない");

        try {
            MultiValueMap<String, String> exportForm = new LinkedMultiValueMap<>();
            exportForm.add("exportType", "2-2");
            exportForm.add("projectIds", String.valueOf(projectId));
            HttpHeaders exportHeaders = new HttpHeaders();
            exportHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<byte[]> exportResponse = restTemplate.exchange(
                    "http://localhost:" + port + "/export/download",
                    HttpMethod.POST, new HttpEntity<>(exportForm, exportHeaders), byte[].class);

            assertEquals(HttpStatus.OK, exportResponse.getStatusCode(),
                    "実HTTPでの様式2-2ダウンロードは成功しなければならない");
            byte[] xlsxBytes = exportResponse.getBody();
            assertNotNull(xlsxBytes);
            assertTrue(xlsxBytes.length > 0);

            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
                evaluator.evaluateAll();

                assertEquals(1, workbook.getNumberOfSheets(), "様式2-2単独出力はシート1枚のみでなければならない");
                Sheet sheet = workbook.getSheetAt(0);

                // ExcelExportService#populate22Summary: writeSafeNumeric(sheet22, 15, 9, totalTransport)
                // 0-indexed row15/col9 = Excel上の J16セル相当（決算額・旅費）。
                Row row = sheet.getRow(15);
                assertNotNull(row, "旅費合計行(J16相当)が存在しなければならない");
                Cell transportCell = row.getCell(9);
                assertNotNull(transportCell, "旅費合計セルが存在しなければならない");

                double actual = transportCell.getNumericCellValue();
                double expected = 9720 + 4000 + 3500; // transportCost + toll(往路) + toll(復路)
                assertEquals(expected, actual, 0.001,
                        "様式2-2の旅費合計セル(J16相当)は、独立計算(9720+4000+3500=17220)と一致しなければならない");
            }
        } finally {
            runInNewTransaction(() -> {
                projectMapper.delete(projectId);
                return null;
            });
        }
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
