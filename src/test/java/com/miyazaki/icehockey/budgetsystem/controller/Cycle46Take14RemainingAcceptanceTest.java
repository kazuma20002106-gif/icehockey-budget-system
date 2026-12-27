package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseTollMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.ExpenseToll;
import com.miyazaki.icehockey.budgetsystem.model.Member;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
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
 * Dex(P4) Take13差し戻しの「安全な範囲で残る受入試験」対応（復元・DB・製品コードの修正は一切行わない、
 * 読み取り専用の実HTTP/実Excel検証のみ）。
 *
 * (1) 様式2-6の通常ケース（燃料代>0円 かつ 有料道路代>0円）で、実際に生成されたxlsxの旅費セルが
 *     交通費のみ（有料道路代を含まない）であることを実証する（ExcelExportService#populate26の
 *     col19直接書込み。これまでの検証は「燃料0円・高速のみ」の例外ケースの安全停止確認が中心で、
 *     通常ケースでの実Excel値での非包含確認は未実施だった）。
 * (2) 年度末総括「様式２－２」のシート間参照数式を、選手強化費(区分1)だけでなくふるさと(区分3)でも
 *     実HTTP出力→実Excel数式評価で確認する（Take13はAE17を未検証のまま区分1のQ17のみ確認していた）。
 *     区分3の新規活動は`ActivityController#save`の既存制約（「選手強化費（区分1）以外の新規活動は
 *     登録できません」、Cycle38 Stage1由来・本Take14の対象外・変更しない）により実HTTP保存経路を
 *     使えないため、ここだけはMapperで直接投入する（出力側の実HTTP・実Excel検証は維持する）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class Cycle46Take14RemainingAcceptanceTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private MemberMapper memberMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private ExpenseTollMapper tollMapper;
    @Autowired private UserSettingService userSettingService;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void realHttpSave_thenRealHttpForm26Export_transportCell_excludesTollEvenWhenFuelCostPresent() throws Exception {
        MultiValueMap<String, String> saveForm = new LinkedMultiValueMap<>();
        saveForm.add("project.name", "強化練習");
        saveForm.add("project.budgetTypeId", "1");
        saveForm.add("project.targetCategory", "成年男子");
        saveForm.add("project.eventDate", LocalDate.now().toString());
        saveForm.add("project.locationVenue", "Take14_2-6通常ケース検証会場");
        saveForm.add("project.locationAccommodation", "宿泊なし");
        saveForm.add("transportRate", "18");
        saveForm.add("participants[0].memberName", "Take14検証選手");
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
                        .filter(p -> "Take14_2-6通常ケース検証会場".equals(p.getLocationVenue()))
                        .map(p -> p.getId())
                        .findFirst().orElse(null));
        assertNotNull(projectId, "保存した活動が実DBに見つからなければならない");

        try {
            MultiValueMap<String, String> exportForm = new LinkedMultiValueMap<>();
            exportForm.add("exportType", "2-6");
            exportForm.add("projectIds", String.valueOf(projectId));
            HttpHeaders exportHeaders = new HttpHeaders();
            exportHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<byte[]> exportResponse = restTemplate.exchange(
                    "http://localhost:" + port + "/export/download",
                    HttpMethod.POST, new HttpEntity<>(exportForm, exportHeaders), byte[].class);

            assertEquals(HttpStatus.OK, exportResponse.getStatusCode(),
                    "実HTTPでの様式2-6ダウンロードは成功しなければならない");
            byte[] xlsxBytes = exportResponse.getBody();
            assertNotNull(xlsxBytes);
            assertTrue(xlsxBytes.length > 0);

            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                Sheet form26Sheet = null;
                for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                    String name = workbook.getSheetName(i);
                    if (name.startsWith("2-6_")) {
                        form26Sheet = workbook.getSheetAt(i);
                        break;
                    }
                }
                assertNotNull(form26Sheet, "様式2-6のシートが生成されていなければならない");

                // ExcelExportService#populate26: startRow=9(0-indexed), col=19 (1人目の旅費セル)。
                Row row = form26Sheet.getRow(9);
                assertNotNull(row, "1人目の旅費行が存在しなければならない");
                Cell transportCell = row.getCell(19);
                assertNotNull(transportCell, "旅費セルが存在しなければならない");

                double actual = transportCell.getNumericCellValue();
                assertEquals(9720.0, actual, 0.001,
                        "様式2-6の旅費セルは交通費のみ(9720円)で、有料道路代(4000+3500円)を含んではならない");

                // 合計行(0-indexed row=39, col=19)も同様に交通費のみであることを確認する。
                Row totalRow = form26Sheet.getRow(39);
                assertNotNull(totalRow, "旅費合計行が存在しなければならない");
                Cell totalCell = totalRow.getCell(19);
                assertNotNull(totalCell, "旅費合計セルが存在しなければならない");
                assertEquals(9720.0, totalCell.getNumericCellValue(), 0.001,
                        "様式2-6の旅費合計セルも交通費のみ(9720円)で、有料道路代を含んではならない");
            }
        } finally {
            final Integer pid = projectId;
            runInNewTransaction(() -> {
                projectMapper.delete(pid);
                return null;
            });
        }
    }

    /**
     * NG-41是正（通番66、`docs/handoff/P4_Rollback/cycle_46_furusato_form23.md`）により、本テストの
     * 当初の前提が変わったため更新する。このテストはもともと、ふるさと(区分3)活動の
     * {@code targetCategory}を未設定のままにすることで、様式２－３下部表（33行、例示行のみ）への
     * 書込み判定（当時のwriteForm23Section）を素通りさせ、その状態でAE17（年度末総括シートが
     * 参照する2-2-1ふるさとJ16）の数式結果が独立計算と一致することを検証していた。
     * NG-41是正で、未設定/空/未知種別の決算額もbyTypeCategoryへ正しく含めるようになった結果、
     * 区分3（ふるさと）には原本に非例示行が一切存在しないため、決算額が1円でもあれば
     * カテゴリの指定有無によらず必ず様式2-3の安全停止対象になる（これはバグではなく、原本の
     * ふるさと欄に対応する入力行が物理的に存在しないという制約そのもの。正しい記載方法は
     * Kazumaxの確認待ちであり、本是正の対象外）。
     * そのため本テストは、(1) この「無カテゴリによる素通り」が閉じられ、安全停止することを
     * 回帰確認する検証へ更新し、(2) 決算額0円の別活動でAE17の数式参照自体が機能すること
     * （独立計算との一致は0円同士になるが、少なくとも数式経路自体は引き続き動作する）を
     * 補足的に確認する。
     */
    @Test
    void realHttpSave_furusatoBudgetType_withUnsetCategoryAndNonZeroCost_nowSafelyStopsAtForm23() throws Exception {
        Integer originalActiveUserId = userSettingService.getActiveUserId();
        Integer createdUserId = null;
        Integer projectId = null;
        try {
            MultiValueMap<String, String> userForm = new LinkedMultiValueMap<>();
            userForm.add("name", "Take14検証担当");
            userForm.add("phoneNumber", "0000000000");
            HttpHeaders userHeaders = new HttpHeaders();
            userHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            restTemplate.postForEntity("http://localhost:" + port + "/users/new",
                    new HttpEntity<>(userForm, userHeaders), String.class);
            createdUserId = userSettingService.getActiveUserId();
            assertNotNull(createdUserId, "実HTTPでの新規ユーザー作成・有効化が成功しなければならない");

            int thisMonth = LocalDate.now().getMonthValue();

            projectId = runInNewTransaction(() -> {
                Project project = new Project();
                project.setName("訪問");
                project.setBudgetTypeId(3);
                // targetCategoryは既知の4区分(成年男子等)を設定しない: ふるさとの様式2-3下部表(33行)は
                // カテゴリ別の行を持たないため、既知区分を設定すると
                // writeForm23Section()が一致行なしで例外停止する(既存の意図した安全停止、対象外)。
                project.setEventDate(LocalDate.now());
                project.setLocationVenue("Take14年度末ふるさとAE17検証会場");
                project.setLocationAccommodation("宿泊なし");
                projectMapper.insert(project);

                Member member = new Member();
                member.setName("Take14ふるさと検証選手");
                member.setRole("選手");
                member.setAge(20);
                memberMapper.insert(member);

                ProjectParticipant participant = new ProjectParticipant();
                participant.setProjectId(project.getId());
                participant.setMemberId(member.getId());
                participantMapper.insert(participant);

                Expense expense = new Expense();
                expense.setProjectParticipantId(participant.getId());
                expense.setTransportMethod("自家用車");
                expense.setTransportRoute("宮崎-検証地");
                expense.setTransportDistanceKm(540);
                expense.setTransportCost(9720);
                expense.setAccommodationCost(0);
                expense.setMiscellaneousCost(0);
                expenseMapper.insert(expense);

                ExpenseToll toll1 = new ExpenseToll();
                toll1.setExpenseId(expense.getId());
                toll1.setSortOrder(1);
                toll1.setDirectionLabel("往路");
                toll1.setRouteLabel("宮崎IC～検証IC");
                toll1.setAmount(4000);
                tollMapper.insert(toll1);

                ExpenseToll toll2 = new ExpenseToll();
                toll2.setExpenseId(expense.getId());
                toll2.setSortOrder(2);
                toll2.setDirectionLabel("復路");
                toll2.setRouteLabel("検証IC～宮崎IC");
                toll2.setAmount(3500);
                tollMapper.insert(toll2);

                return project.getId();
            });
            assertNotNull(projectId, "投入した活動のIDが得られなければならない");

            int fiscalYear = LocalDate.now().getMonthValue() >= 4
                    ? LocalDate.now().getYear() : LocalDate.now().getYear() - 1;
            String exportUrl = "http://localhost:" + port + "/activity/export/annual"
                    + "?year=" + fiscalYear + "&budgetTypeId=3&month=" + thisMonth;
            ResponseEntity<String> exportResponse = restTemplate.getForEntity(exportUrl, String.class);

            // NG-41是正後: 決算額(9720+4000+3500=17220円)が1円でもあり、かつ区分3には原本に
            // 非例示行が存在しないため、カテゴリ未設定のままでも必ず安全停止する
            // （以前はisKnownCategory()フィルタでbyTypeCategoryから除外され素通りしていた）。
            assertEquals(HttpStatus.OK, exportResponse.getStatusCode(),
                    "安全停止はredirect経由の200であり、HTTP 500になってはならない");
            assertTrue(exportResponse.getBody() != null && exportResponse.getBody().contains("様式2-3"),
                    "カテゴリ未設定のふるさと決算額も様式2-3の安全停止案内で止まらなければならない: "
                            + exportResponse.getBody());
        } finally {
            final Integer pid = projectId;
            if (pid != null) {
                runInNewTransaction(() -> {
                    projectMapper.delete(pid);
                    return null;
                });
            }
            if (originalActiveUserId != null) {
                userSettingService.setActiveUserId(originalActiveUserId);
            }
        }
    }

    /**
     * NG-41是正で上記テストの前提が崩れたため補足する: ふるさと(区分3)の決算額が0円の場合は
     * 様式2-3の安全停止対象外（既存契約どおり）であり、年度末出力は通常どおり成功する。
     * AE17（'様式２－２－１　事業別決算書（ふるさと）'!J16を参照する数式）の参照経路自体が
     * 引き続き機能していることを確認する（独立計算との一致は0円同士になり、Take14当初の
     * 非0円での検証はNG-41是正の結果できなくなったため置き換え）。
     */
    @Test
    void realHttpSave_furusatoBudgetType_withZeroCost_annualExportSucceeds_ae17FormulaStillEvaluates() throws Exception {
        Integer originalActiveUserId = userSettingService.getActiveUserId();
        Integer createdUserId = null;
        Integer projectId = null;
        try {
            MultiValueMap<String, String> userForm = new LinkedMultiValueMap<>();
            userForm.add("name", "Take14検証担当2");
            userForm.add("phoneNumber", "0000000000");
            HttpHeaders userHeaders = new HttpHeaders();
            userHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            restTemplate.postForEntity("http://localhost:" + port + "/users/new",
                    new HttpEntity<>(userForm, userHeaders), String.class);
            createdUserId = userSettingService.getActiveUserId();
            assertNotNull(createdUserId, "実HTTPでの新規ユーザー作成・有効化が成功しなければならない");

            int thisMonth = LocalDate.now().getMonthValue();

            projectId = runInNewTransaction(() -> {
                Project project = new Project();
                project.setName("訪問");
                project.setBudgetTypeId(3);
                project.setEventDate(LocalDate.now());
                project.setLocationVenue("Take14年度末ふるさとAE17_0円検証会場");
                project.setLocationAccommodation("宿泊なし");
                projectMapper.insert(project);

                Member member = new Member();
                member.setName("Take14ふるさと0円検証選手");
                member.setRole("選手");
                member.setAge(20);
                memberMapper.insert(member);

                ProjectParticipant participant = new ProjectParticipant();
                participant.setProjectId(project.getId());
                participant.setMemberId(member.getId());
                participantMapper.insert(participant);

                Expense expense = new Expense();
                expense.setProjectParticipantId(participant.getId());
                expense.setTransportMethod("自家用車");
                expense.setTransportRoute("宮崎-検証地");
                expense.setTransportDistanceKm(0);
                expense.setTransportCost(0);
                expense.setAccommodationCost(0);
                expense.setMiscellaneousCost(0);
                expenseMapper.insert(expense);

                return project.getId();
            });
            assertNotNull(projectId);

            int fiscalYear = LocalDate.now().getMonthValue() >= 4
                    ? LocalDate.now().getYear() : LocalDate.now().getYear() - 1;
            String exportUrl = "http://localhost:" + port + "/activity/export/annual"
                    + "?year=" + fiscalYear + "&budgetTypeId=3&month=" + thisMonth;
            ResponseEntity<byte[]> exportResponse = restTemplate.getForEntity(exportUrl, byte[].class);
            assertEquals(HttpStatus.OK, exportResponse.getStatusCode(),
                    "決算額0円なら様式2-3の安全停止対象外であり、通常どおり200でxlsxが返らなければならない");
            byte[] xlsxBytes = exportResponse.getBody();
            assertNotNull(xlsxBytes);
            assertTrue(xlsxBytes.length > 0);

            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
                evaluator.evaluateAll();

                Sheet overview = workbook.getSheet("様式２－２");
                assertNotNull(overview, "様式２－２（年度末総括）シートが生成されていなければならない");

                Row row17 = overview.getRow(16);
                assertNotNull(row17, "様式２－２のJ17相当行が存在しなければならない");
                Cell ae17 = row17.getCell(30);
                assertNotNull(ae17, "様式２－２のAE17セルが存在しなければならない（数式参照経路自体は維持される）");
                assertEquals(0.0, ae17.getNumericCellValue(), 0.001,
                        "決算額0円のため、AE17も0円で独立計算と一致する");
            }
        } finally {
            final Integer pid = projectId;
            if (pid != null) {
                runInNewTransaction(() -> {
                    projectMapper.delete(pid);
                    return null;
                });
            }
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
