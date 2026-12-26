package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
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
 * Dex(P4) Take2差し戻し（通番59）対応。復元・DB・製品コードの修正は一切行わず、
 * 隔離された使い捨てDBコンテナ（合成データのみ、既存volume/本番DBには接続しない）での
 * 読み取り専用の実HTTP/実Excel検証のみを行う。
 *
 * Take2 P4指摘1「入力した宿泊費が正しく出力・集計された証拠ではない」への対応。
 * populate26(様式2-6)は宿泊費欄を持たない設計（Cycle 38 Stage2確定仕様、ExcelExportService.java
 * populate26のJavadoc参照）であり、宿泊費は様式2-4側(populate24Side, row=21)にのみ集計される。
 * したがって本Takeでは様式2-4を対象に、(1)単一活動での宿泊費合計・内訳セルの一致、
 * (2)複数活動（左右2面構成）での宿泊費・交通費が互いに混ざらず活動ごとに独立して反映されることを
 * 実HTTP保存→実HTTP出力→実Excel読み取りで検証する。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class Cycle46Take3RemainingAcceptanceTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void form24_accommodationCostTotalAndBreakdown_singleProject() throws Exception {
        MultiValueMap<String, String> saveForm = new LinkedMultiValueMap<>();
        saveForm.add("project.name", "強化練習");
        saveForm.add("project.budgetTypeId", "1");
        saveForm.add("project.targetCategory", "成年男子");
        saveForm.add("project.eventDate", LocalDate.now().toString());
        saveForm.add("project.accommodationNights", "2");
        saveForm.add("project.locationVenue", "Take3_宿泊費検証会場");
        saveForm.add("project.locationAccommodation", "検証宿泊施設");
        saveForm.add("transportRate", "18");

        saveForm.add("participants[0].memberName", "Take3検証選手A");
        saveForm.add("participants[0].memberRole", "選手");
        saveForm.add("participants[0].memberAge", "20");
        saveForm.add("participants[0].isAccommodated", "true");
        saveForm.add("expenses[0].transportMethod", "自家用車");
        saveForm.add("expenses[0].transportRoute", "宮崎-検証地A");
        saveForm.add("expenses[0].transportDistanceKm", "100");
        saveForm.add("expenses[0].transportCost", "1800");
        saveForm.add("expenses[0].accommodationCost", "8000");
        saveForm.add("expenses[0].miscellaneousCost", "0");

        saveForm.add("participants[1].memberName", "Take3検証選手B");
        saveForm.add("participants[1].memberRole", "選手");
        saveForm.add("participants[1].memberAge", "22");
        saveForm.add("participants[1].isAccommodated", "true");
        saveForm.add("expenses[1].transportMethod", "自家用車");
        saveForm.add("expenses[1].transportRoute", "宮崎-検証地B");
        saveForm.add("expenses[1].transportDistanceKm", "100");
        saveForm.add("expenses[1].transportCost", "1800");
        saveForm.add("expenses[1].accommodationCost", "8000");
        saveForm.add("expenses[1].miscellaneousCost", "0");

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
                        .filter(p -> "Take3_宿泊費検証会場".equals(p.getLocationVenue()))
                        .map(Project::getId)
                        .findFirst().orElse(null));
        assertNotNull(projectId, "保存した活動が実DBに見つからなければならない");

        try {
            byte[] xlsxBytes = exportForm24(projectId);

            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                Sheet form24Sheet = findSheetByPrefix(workbook, "2-4_");
                assertNotNull(form24Sheet, "様式2-4のシートが生成されていなければならない");

                // 宿泊費合計(row=21, col=3, colOffset=0): 2人分8000+8000=16000円
                Cell accomTotal = form24Sheet.getRow(21).getCell(3);
                assertEquals(16000.0, accomTotal.getNumericCellValue(), 0.001,
                        "宿泊費合計セルは2人分の宿泊費合計(16000円)でなければならない");

                // 内訳: 人数(accommodatedCount=2)×泊数(2)=4で割り切れるため、単価4000円・人数2・泊数2が書込まれる。
                Cell rateCell = form24Sheet.getRow(21).getCell(8);
                Cell countCell = form24Sheet.getRow(21).getCell(13);
                Cell daysCell = form24Sheet.getRow(21).getCell(17);
                assertEquals(4000.0, rateCell.getNumericCellValue(), 0.001, "宿泊費の単価内訳(16000/4=4000円)");
                assertEquals(2.0, countCell.getNumericCellValue(), 0.001, "宿泊費の人数内訳(2人)");
                assertEquals(2.0, daysCell.getNumericCellValue(), 0.001, "宿泊費の泊数内訳(2泊)");

                // 交通費合計(row=20, col=3): 2人分1800+1800=3600円(宿泊費と混ざらない)
                Cell transportTotal = form24Sheet.getRow(20).getCell(3);
                assertEquals(3600.0, transportTotal.getNumericCellValue(), 0.001,
                        "交通費合計セルは宿泊費を含まない(3600円)");
            }
        } finally {
            final Integer pid = projectId;
            runInNewTransaction(() -> { projectMapper.delete(pid); return null; });
        }
    }

    @Test
    void form24_multipleActivitiesSharedSheet_accommodationAndTransportIndependentPerSide() throws Exception {
        Integer projectId1 = null;
        Integer projectId2 = null;
        try {
            // 左面(colOffset=0)想定: 先の日付。右面(colOffset=17)想定: 後の日付。
            // ExcelExportService#renderForm24Groupのソート(eventDate→id)に従う。
            LocalDate earlierDate = LocalDate.now().minusDays(1);
            LocalDate laterDate = LocalDate.now();

            projectId1 = saveSingleParticipantProject(
                    "強化練習", "Take3_複数活動左面会場", earlierDate, 2500, 8000);
            projectId2 = saveSingleParticipantProject(
                    "遠征試合", "Take3_複数活動右面会場", laterDate, 4500, 5000);

            byte[] xlsxBytes = exportForm24(projectId1, projectId2);

            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                assertEquals(1, countSheetsByPrefix(workbook, "2-4_"),
                        "同一区分・同一カテゴリの2活動は左右1面にまとまった1シートに収まらなければならない");
                Sheet form24Sheet = findSheetByPrefix(workbook, "2-4_");
                assertNotNull(form24Sheet);

                // 左面(colOffset=0): 活動1の交通費2500円・宿泊費8000円のみ。
                assertEquals(2500.0, form24Sheet.getRow(20).getCell(3).getNumericCellValue(), 0.001,
                        "左面の交通費は活動1の値(2500円)のみで活動2と混ざってはならない");
                assertEquals(8000.0, form24Sheet.getRow(21).getCell(3).getNumericCellValue(), 0.001,
                        "左面の宿泊費は活動1の値(8000円)のみで活動2と混ざってはならない");

                // 右面(colOffset=17, 列=3+17=20 / 21+17=38): 活動2の交通費4500円・宿泊費5000円のみ。
                assertEquals(4500.0, form24Sheet.getRow(20).getCell(20).getNumericCellValue(), 0.001,
                        "右面の交通費は活動2の値(4500円)のみで活動1と混ざってはならない");
                assertEquals(5000.0, form24Sheet.getRow(21).getCell(20).getNumericCellValue(), 0.001,
                        "右面の宿泊費は活動2の値(5000円)のみで活動1と混ざってはならない");
            }
        } finally {
            final Integer pid1 = projectId1;
            final Integer pid2 = projectId2;
            if (pid1 != null) runInNewTransaction(() -> { projectMapper.delete(pid1); return null; });
            if (pid2 != null) runInNewTransaction(() -> { projectMapper.delete(pid2); return null; });
        }
    }

    private Integer saveSingleParticipantProject(String projectName, String venue, LocalDate eventDate,
                                                   int transportCost, int accommodationCost) {
        MultiValueMap<String, String> saveForm = new LinkedMultiValueMap<>();
        saveForm.add("project.name", projectName);
        saveForm.add("project.budgetTypeId", "1");
        saveForm.add("project.targetCategory", "成年男子");
        saveForm.add("project.eventDate", eventDate.toString());
        saveForm.add("project.accommodationNights", "1");
        saveForm.add("project.locationVenue", venue);
        saveForm.add("project.locationAccommodation", "検証宿泊施設");
        saveForm.add("transportRate", "18");

        saveForm.add("participants[0].memberName", "Take3検証選手_" + venue);
        saveForm.add("participants[0].memberRole", "選手");
        saveForm.add("participants[0].memberAge", "20");
        saveForm.add("participants[0].isAccommodated", "true");
        saveForm.add("expenses[0].transportMethod", "自家用車");
        saveForm.add("expenses[0].transportRoute", "宮崎-" + venue);
        saveForm.add("expenses[0].transportDistanceKm", "100");
        saveForm.add("expenses[0].transportCost", String.valueOf(transportCost));
        saveForm.add("expenses[0].accommodationCost", String.valueOf(accommodationCost));
        saveForm.add("expenses[0].miscellaneousCost", "0");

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
                        .filter(p -> venue.equals(p.getLocationVenue()))
                        .map(Project::getId)
                        .findFirst().orElse(null));
        assertNotNull(projectId, "保存した活動(" + venue + ")が実DBに見つからなければならない");
        return projectId;
    }

    private byte[] exportForm24(Integer... projectIds) {
        MultiValueMap<String, String> exportForm = new LinkedMultiValueMap<>();
        exportForm.add("exportType", "2-4");
        for (Integer id : projectIds) {
            exportForm.add("projectIds", String.valueOf(id));
        }
        HttpHeaders exportHeaders = new HttpHeaders();
        exportHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        ResponseEntity<byte[]> exportResponse = restTemplate.exchange(
                "http://localhost:" + port + "/export/download",
                HttpMethod.POST, new HttpEntity<>(exportForm, exportHeaders), byte[].class);
        assertEquals(HttpStatus.OK, exportResponse.getStatusCode());
        byte[] xlsxBytes = exportResponse.getBody();
        assertNotNull(xlsxBytes);
        return xlsxBytes;
    }

    private Sheet findSheetByPrefix(XSSFWorkbook workbook, String prefix) {
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            if (workbook.getSheetName(i).startsWith(prefix)) {
                return workbook.getSheetAt(i);
            }
        }
        return null;
    }

    private int countSheetsByPrefix(XSSFWorkbook workbook, String prefix) {
        int count = 0;
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            if (workbook.getSheetName(i).startsWith(prefix)) count++;
        }
        return count;
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
