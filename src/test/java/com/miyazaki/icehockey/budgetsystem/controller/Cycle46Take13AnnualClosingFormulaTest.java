package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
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
 * Dex(P4) Take12差し戻し T1/T6: これまでの実Excel検証は、legacy単独exportForm22Summary
 * （SHEET_22＝様式２－２－１の直接書込みセル）止まりであり、年度末総括様式「様式２－２」
 * （SHEET_22_OVERVIEW）がQ17='様式２－２－１（選手強化費）'!J16 等のシート間参照数式を
 * 経てJ17=SUM(Q17:AK18)で合算する経路は未検証だった。本テストは、実HTTPで有料道路代を
 * 含む活動を保存し、実HTTPで年度末決算書類一式（GET /activity/export/annual、
 * ActivityController#exportAnnual→ExcelExportService#exportAnnualClosingBook）をダウンロードし、
 * Apache POIでワークブック全体のFormulaEvaluatorを実行した上で、様式２－２シートのJ17セル
 * （シート間参照数式の最終合算値）が独立計算(9720+4000+3500=17220円)と一致することを検証する。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class Cycle46Take13AnnualClosingFormulaTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private UserSettingService userSettingService;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void realHttpSave_thenRealHttpAnnualExport_sheet22OverviewJ17_matchesIndependentCalculation() throws Exception {
        Integer originalActiveUserId = userSettingService.getActiveUserId();
        Integer createdUserId = null;
        Integer projectId = null;
        try {
            // 0. 年度末出力にはF-3の操作ユーザー設定が必須。実HTTP(/users/new)でユーザーを作成・有効化する。
            MultiValueMap<String, String> userForm = new LinkedMultiValueMap<>();
            userForm.add("name", "Take13検証担当");
            userForm.add("phoneNumber", "0000000000");
            HttpHeaders userHeaders = new HttpHeaders();
            userHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            restTemplate.postForEntity("http://localhost:" + port + "/users/new",
                    new HttpEntity<>(userForm, userHeaders), String.class);
            createdUserId = userSettingService.getActiveUserId();
            assertNotNull(createdUserId, "実HTTPでの新規ユーザー作成・有効化が成功しなければならない");

            // 1. 実HTTPで活動を保存する（区分1「強化練習」、自家用車・距離540km・交通費9720円、
            //    有料道路代2件(往路4000円/復路3500円)）。
            int thisMonth = LocalDate.now().getMonthValue();
            MultiValueMap<String, String> saveForm = new LinkedMultiValueMap<>();
            saveForm.add("project.name", "強化練習");
            saveForm.add("project.budgetTypeId", "1");
            saveForm.add("project.targetCategory", "成年男子");
            saveForm.add("project.eventDate", LocalDate.now().toString());
            saveForm.add("project.locationVenue", "Take13年度末J17検証会場");
            saveForm.add("project.locationAccommodation", "宿泊なし");
            saveForm.add("transportRate", "18");
            saveForm.add("participants[0].memberName", "Take13検証選手");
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

            projectId = runInNewTransaction(() ->
                    projectMapper.findAll().stream()
                            .filter(p -> "Take13年度末J17検証会場".equals(p.getLocationVenue()))
                            .map(p -> p.getId())
                            .findFirst().orElse(null));
            assertNotNull(projectId, "保存した活動が実DBに見つからなければならない");

            // 2. 実HTTPで年度末決算書類一式をダウンロードする(GET /activity/export/annual)。
            int fiscalYear = LocalDate.now().getMonthValue() >= 4
                    ? LocalDate.now().getYear() : LocalDate.now().getYear() - 1;
            // projectName(日本語)をURL文字列へ直接埋め込むとRestTemplateの二重エンコードで一致しなくなる
            // おそれがあるため、budgetTypeId・monthだけで絞り込む(他テストのデータは各テストのtry/finallyで
            // 既に削除済みの前提。実行時刻またぎでmonthが変わる可能性を避けるため、念のためyearも絞る)。
            String exportUrl = "http://localhost:" + port + "/activity/export/annual"
                    + "?year=" + fiscalYear + "&budgetTypeId=1&month=" + thisMonth;
            ResponseEntity<byte[]> exportResponse = restTemplate.getForEntity(exportUrl, byte[].class);
            assertEquals(HttpStatus.OK, exportResponse.getStatusCode(),
                    "実HTTPでの年度末決算書類ダウンロードは成功しなければならない(リダイレクトではなく200)");
            byte[] xlsxBytes = exportResponse.getBody();
            assertNotNull(xlsxBytes);
            assertTrue(xlsxBytes.length > 0, "安全停止していれば出力は空のはずだが、正常系のため中身がなければならない");

            // 3. 実際に生成されたxlsxをApache POIで開き、ワークブック全体の数式を再評価する。
            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
                evaluator.evaluateAll();

                Sheet overview = workbook.getSheet("様式２－２");
                assertNotNull(overview, "様式２－２（年度末総括）シートが生成されていなければならない");

                // テンプレート実測(書類.xlsx): J17 = SUM(Q17:AK18)、
                // Q17 = '様式２－２－１　事業別決算書（選手強化費）'!J16
                //     （ExcelExportService#writeTraining221: row15,col9=totalTransportCost合算）。
                // 0-indexed row16/col9 = Excel上のJ17セル。
                Row row17 = overview.getRow(16);
                assertNotNull(row17, "様式２－２のJ17相当行が存在しなければならない");
                Cell j17 = row17.getCell(9);
                assertNotNull(j17, "様式２－２のJ17相当セルが存在しなければならない");

                double actual = j17.getNumericCellValue();
                double expected = 9720 + 4000 + 3500; // transportCost + toll(往路) + toll(復路)
                assertEquals(expected, actual, 0.001,
                        "様式２－２のJ17（シート間参照数式によるQ17経由の選手強化費交通費合算）は、"
                                + "独立計算(9720+4000+3500=17220)と一致しなければならない");

                // Q17自体も、参照元の2-2-1シートJ16と同じ値を指していることを明示的に確認する。
                Cell q17 = row17.getCell(16);
                assertNotNull(q17, "様式２－２のQ17セルが存在しなければならない");
                assertEquals(expected, q17.getNumericCellValue(), 0.001,
                        "Q17は2-2-1(選手強化費)のJ16を参照する数式であり、同じ値でなければならない");
            }
        } finally {
            final Integer pid = projectId;
            if (pid != null) {
                runInNewTransaction(() -> {
                    projectMapper.delete(pid);
                    return null;
                });
            }
            // 作成した検証用ユーザーをactiveから外し、元のactiveUser設定へ戻す(他テストへの影響を避ける)。
            if (originalActiveUserId != null) {
                userSettingService.setActiveUserId(originalActiveUserId);
            }
        }
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
