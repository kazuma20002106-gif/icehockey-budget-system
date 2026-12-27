package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseTollMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take2差し戻し（通番56）対応。復元・DB・製品コードの修正は一切行わず、
 * 隔離された使い捨てDBコンテナ（合成データのみ、既存volume/本番DBには接続しない）での
 * 読み取り専用の実HTTP/実Excel検証のみを行う。
 *
 * (1) T2相当: 複数参加者・公共交通・宿泊費を含む通常ケースで、様式2-6の個人別セル・合計セルが
 *     正しく分離されることを実証する。
 * (2) ふるさと(区分3)に既知カテゴリ（例: 成年男子）の内示額を設定すると、様式2-3下部表(33行、
 *     例示行のみ)の{@code findCategoryRow}が一致行なしとなり、既存のpreflight群では捕捉されず
 *     {@code IllegalStateException}が年度末出力の実HTTP呼び出しへ未捕捉のまま伝播し、HTTP 500で
 *     終わることを実証する（cycle_46_furusato_category_investigation.mdの根本原因の再実証。
 *     安全な「既知の停止」ではなく、他の非互換チェックのような安全なredirectを欠いた未捕捉例外である
 *     ことを示す）。製品コードの修正はこのTakeでも行わない。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class Cycle46Take2RemainingAcceptanceTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private MemberMapper memberMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private ExpenseTollMapper tollMapper;
    @Autowired private BudgetAllocationMapper budgetAllocationMapper;
    @Autowired private UserSettingService userSettingService;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void realHttpSave_multipleParticipantsWithTollAndAccommodation_form26CellsSeparatePerParticipant() throws Exception {
        MultiValueMap<String, String> saveForm = new LinkedMultiValueMap<>();
        saveForm.add("project.name", "強化練習");
        saveForm.add("project.budgetTypeId", "1");
        saveForm.add("project.targetCategory", "成年男子");
        saveForm.add("project.eventDate", LocalDate.now().toString());
        saveForm.add("project.locationVenue", "Take2_T2複数参加者検証会場");
        saveForm.add("project.locationAccommodation", "検証宿泊施設");
        saveForm.add("transportRate", "18");

        saveForm.add("participants[0].memberName", "Take2検証選手A");
        saveForm.add("participants[0].memberRole", "選手");
        saveForm.add("participants[0].memberAge", "20");
        saveForm.add("expenses[0].transportMethod", "自家用車");
        saveForm.add("expenses[0].transportRoute", "宮崎-検証地A");
        saveForm.add("expenses[0].transportDistanceKm", "540");
        saveForm.add("expenses[0].transportCost", "9720");
        saveForm.add("expenses[0].accommodationCost", "8000");
        saveForm.add("expenses[0].miscellaneousCost", "0");
        saveForm.add("expenses[0].tolls[0].directionLabel", "往路");
        saveForm.add("expenses[0].tolls[0].routeLabel", "宮崎IC～検証IC");
        saveForm.add("expenses[0].tolls[0].amount", "4000");
        saveForm.add("expenses[0].tolls[0].sortOrder", "1");

        saveForm.add("participants[1].memberName", "Take2検証選手B");
        saveForm.add("participants[1].memberRole", "選手");
        saveForm.add("participants[1].memberAge", "22");
        saveForm.add("expenses[1].transportMethod", "公共交通機関");
        saveForm.add("expenses[1].transportRoute", "公共交通-検証地B");
        saveForm.add("expenses[1].transportDistanceKm", "0");
        saveForm.add("expenses[1].transportCost", "6200");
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
                        .filter(p -> "Take2_T2複数参加者検証会場".equals(p.getLocationVenue()))
                        .map(Project::getId)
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
            assertEquals(HttpStatus.OK, exportResponse.getStatusCode());
            byte[] xlsxBytes = exportResponse.getBody();
            assertNotNull(xlsxBytes);

            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsxBytes))) {
                Sheet form26Sheet = null;
                for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                    if (workbook.getSheetName(i).startsWith("2-6_")) {
                        form26Sheet = workbook.getSheetAt(i);
                        break;
                    }
                }
                assertNotNull(form26Sheet, "様式2-6のシートが生成されていなければならない");

                // 1人目(row=9)は交通費9720円のみ(toll非包含)。
                Cell p1Cell = form26Sheet.getRow(9).getCell(19);
                assertEquals(9720.0, p1Cell.getNumericCellValue(), 0.001,
                        "1人目の旅費セルは交通費のみ(9720円)でtollを含んではならない");

                // 2人目(ExcelExportService#populate26: startRow=9,block=3の1人目分ずれでrow=12)は
                // 公共交通費6200円。
                Cell p2Cell = form26Sheet.getRow(12).getCell(19);
                assertEquals(6200.0, p2Cell.getNumericCellValue(), 0.001,
                        "2人目の旅費セルは公共交通費のみ(6200円)でなければならない");

                // 合計行(row=39)は2人分の合計(9720+6200=15920円)。
                Cell totalCell = form26Sheet.getRow(39).getCell(19);
                assertEquals(15920.0, totalCell.getNumericCellValue(), 0.001,
                        "旅費合計セルは2人分の交通費合計(15920円)でtollを含んではならない");
            }
        } finally {
            final Integer pid = projectId;
            runInNewTransaction(() -> { projectMapper.delete(pid); return null; });
        }
    }

    /**
     * NG-39是正（通番61、Dex(P2)契約 docs/handoff/P2_Dex_to_CC/cycle_46_furusato_form23.md）により、
     * この再現シナリオは安全なredirect（302→既存一覧へ日本語案内）へ是正済み。本テストは旧Take2時点の
     * 「未捕捉のHTTP 500になる」という欠陥の再現ではなく、是正後の回帰確認として残す
     * （HTTP 500にならないこと・最終的に安全な案内画面が表示されることを検証する）。
     */
    @Test
    void furusatoKnownCategoryAllocation_annualExport_nowSafelyRedirectsNotHttp500() throws Exception {
        Integer originalActiveUserId = userSettingService.getActiveUserId();
        Integer createdUserId = null;
        Integer projectId = null;
        Integer allocationId = null;
        try {
            MultiValueMap<String, String> userForm = new LinkedMultiValueMap<>();
            userForm.add("name", "Take2検証担当");
            userForm.add("phoneNumber", "0000000000");
            HttpHeaders userHeaders = new HttpHeaders();
            userHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            restTemplate.postForEntity("http://localhost:" + port + "/users/new",
                    new HttpEntity<>(userForm, userHeaders), String.class);
            createdUserId = userSettingService.getActiveUserId();
            assertNotNull(createdUserId, "実HTTPでの新規ユーザー作成・有効化が成功しなければならない");

            int fiscalYear = LocalDate.now().getMonthValue() >= 4
                    ? LocalDate.now().getYear() : LocalDate.now().getYear() - 1;
            int thisMonth = LocalDate.now().getMonthValue();

            // ふるさと(区分3)の活動を1件、年度末出力の対象として実在させる（既存の様式2-3検証と同じ
            // Mapper直接投入。区分1以外の新規活動はActivityController#saveの既存制約で
            // 実HTTP保存経路を使えないため）。targetCategoryはここでは未設定のままにする。
            projectId = runInNewTransaction(() -> {
                Project project = new Project();
                project.setName("訪問");
                project.setBudgetTypeId(3);
                project.setEventDate(LocalDate.now());
                project.setLocationVenue("Take2ふるさと2-3例示行再現会場");
                project.setLocationAccommodation("宿泊なし");
                projectMapper.insert(project);

                Member member = new Member();
                member.setName("Take2ふるさと検証選手");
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
                return project.getId();
            });
            assertNotNull(projectId);

            // ここが再現の核心: ふるさと(区分3)の内示額を、様式2-3が本来対象とする
            // 既知4区分の1つ「成年男子」で登録する（利用者が通常の予算内示入力画面から
            // 行い得る操作であり、合成データでも実際のMapper経由で同じ経路を再現する）。
            BudgetAllocation allocation = new BudgetAllocation();
            allocation.setFiscalYear(fiscalYear);
            allocation.setBudgetTypeId(3);
            allocation.setTargetCategory("成年男子");
            allocation.setAllocatedAmount(300000L);
            budgetAllocationMapper.upsert(allocation);
            BudgetAllocation inserted = budgetAllocationMapper.findOne(fiscalYear, 3, "成年男子");
            assertNotNull(inserted, "合成の内示額行が実DBに投入されていなければならない");
            allocationId = inserted.getId();

            String exportUrl = "http://localhost:" + port + "/activity/export/annual"
                    + "?year=" + fiscalYear + "&budgetTypeId=3&month=" + thisMonth;
            ResponseEntity<String> exportResponse = restTemplate.getForEntity(exportUrl, String.class);

            // NG-39是正後: preflightForm23Compatibility()がExcel生成前に検出し、/activityへ
            // 安全にredirectされる（TestRestTemplateはGETのリダイレクトを既定で追従するため、
            // 最終応答は/activity一覧ページの200になる）。もはやHTTP 500にはならない。
            assertEquals(HttpStatus.OK, exportResponse.getStatusCode(),
                    "NG-39是正後は安全なredirectとなり、HTTP 500にならない");
            assertTrue(exportResponse.getBody() != null
                            && exportResponse.getBody().contains("様式2-3"),
                    "最終的に様式2-3の安全停止案内が表示されなければならない: " + exportResponse.getBody());
        } finally {
            final Integer pid = projectId;
            if (pid != null) {
                runInNewTransaction(() -> { projectMapper.delete(pid); return null; });
            }
            if (allocationId != null) {
                final int aid = allocationId;
                runInNewTransaction(() -> {
                    // BudgetAllocationMapperにdeleteが無いため、内示額を0円へ戻して無害化する
                    // （upsertはfiscalYear+budgetTypeId+targetCategoryキーで上書きされる設計）。
                    BudgetAllocation reset = new BudgetAllocation();
                    reset.setFiscalYear(fiscalYear());
                    reset.setBudgetTypeId(3);
                    reset.setTargetCategory("成年男子");
                    reset.setAllocatedAmount(0L);
                    budgetAllocationMapper.upsert(reset);
                    return null;
                });
            }
            if (originalActiveUserId != null) {
                userSettingService.setActiveUserId(originalActiveUserId);
            }
        }
    }

    private int fiscalYear() {
        return LocalDate.now().getMonthValue() >= 4
                ? LocalDate.now().getYear() : LocalDate.now().getYear() - 1;
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
