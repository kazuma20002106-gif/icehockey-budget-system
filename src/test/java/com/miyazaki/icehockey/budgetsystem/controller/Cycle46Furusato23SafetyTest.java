package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Member;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.service.ExcelExportService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * NG-39是正（通番61: 起動 [61: C46: Dex(P2) ⇒ CC(P3)]、実装契約
 * docs/handoff/P2_Dex_to_CC/cycle_46_furusato_form23.md、設計 docs/handoff/P1_Air_Blueprint/cycle_46_furusato_form23.md）の
 * 受入対応表F23-1〜F23-6を、合成データのみ・使い捨てDBコンテナで検証する。
 * 既存DB・volume・backupsへの接続・読取は一切行わない。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class Cycle46Furusato23SafetyTest {

    @LocalServerPort
    private int port;

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ProjectMapper projectMapper;
    @Autowired private MemberMapper memberMapper;
    @Autowired private ProjectParticipantMapper participantMapper;
    @Autowired private ExpenseMapper expenseMapper;
    @Autowired private BudgetAllocationMapper budgetAllocationMapper;
    @Autowired private UserSettingService userSettingService;
    @Autowired private ExcelExportService excelExportService;
    @Autowired private PlatformTransactionManager transactionManager;

    private int fiscalYear() {
        return LocalDate.now().getMonthValue() >= 4
                ? LocalDate.now().getYear() : LocalDate.now().getYear() - 1;
    }

    private Integer ensureActiveUser() {
        Integer existing = userSettingService.getActiveUserId();
        if (existing != null) return existing;
        MultiValueMap<String, String> userForm = new LinkedMultiValueMap<>();
        userForm.add("name", "NG39検証担当");
        userForm.add("phoneNumber", "0000000000");
        HttpHeaders userHeaders = new HttpHeaders();
        userHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        restTemplate.postForEntity("http://localhost:" + port + "/users/new",
                new HttpEntity<>(userForm, userHeaders), String.class);
        return userSettingService.getActiveUserId();
    }

    /** ふるさと(区分3)の活動をMapper直接投入する（新規活動はActivityController#saveの既存制約で区分1のみのため）。 */
    private Integer insertFurusatoProject(String venue, String category, int transportCost) {
        return insertProject(3, "訪問", venue, category, transportCost);
    }

    /** 任意の補助金区分の活動をMapper直接投入する（他のpreflight同様、既存契約から区分1の公式名称は「強化練習」）。 */
    private Integer insertProject(int budgetTypeId, String name, String venue, String category, int transportCost) {
        return runInNewTransaction(() -> {
            Project project = new Project();
            project.setName(name);
            project.setBudgetTypeId(budgetTypeId);
            project.setTargetCategory(category);
            project.setEventDate(LocalDate.now());
            project.setLocationVenue(venue);
            project.setLocationAccommodation("宿泊なし");
            projectMapper.insert(project);

            Member member = new Member();
            member.setName("NG39検証選手_" + venue);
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
            expense.setTransportRoute("宮崎-" + venue);
            expense.setTransportDistanceKm(100);
            expense.setTransportCost(transportCost);
            expense.setAccommodationCost(0);
            expense.setMiscellaneousCost(0);
            expenseMapper.insert(expense);
            return project.getId();
        });
    }

    private void upsertAllocation(int fiscalYear, int budgetTypeId, String category, long amount) {
        runInNewTransaction(() -> {
            BudgetAllocation allocation = new BudgetAllocation();
            allocation.setFiscalYear(fiscalYear);
            allocation.setBudgetTypeId(budgetTypeId);
            allocation.setTargetCategory(category);
            allocation.setAllocatedAmount(amount);
            budgetAllocationMapper.upsert(allocation);
            return null;
        });
    }

    private void deleteProject(Integer projectId) {
        if (projectId == null) return;
        runInNewTransaction(() -> { projectMapper.delete(projectId); return null; });
    }

    @Test
    void f23_1_decidedOnly_allThreeRoutes_safelyRedirect_notHttp500() throws Exception {
        ensureActiveUser();
        int year = fiscalYear();
        Integer projectId = null;
        try {
            projectId = insertFurusatoProject("NG39_F23-1_決算のみ会場", "成年男子", 9720);

            // legacy直URL
            String annualUrl = "http://localhost:" + port + "/activity/export/annual?year=" + year + "&budgetTypeId=3";
            ResponseEntity<String> annualResp = restTemplate.getForEntity(annualUrl, String.class);
            assertEquals(HttpStatus.OK, annualResp.getStatusCode(), "legacy annualはHTTP 500にならない");
            assertTrue(annualResp.getBody() != null && annualResp.getBody().contains("様式2-3"),
                    "legacy annualの最終画面に様式2-3の安全停止案内が出る: " + annualResp.getBody());

            // /export/year/download
            MultiValueMap<String, String> downloadForm = buildYearForm(year, "filtered", 3);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<String> downloadResp = restTemplate.postForEntity(
                    "http://localhost:" + port + "/export/year/download",
                    new HttpEntity<>(downloadForm, headers), String.class);
            assertEquals(HttpStatus.OK, downloadResp.getStatusCode(), "/export/year/downloadはHTTP 500にならない");
            assertTrue(downloadResp.getBody() != null && downloadResp.getBody().contains("様式2-3"),
                    "/export/year/downloadの最終画面に様式2-3の安全停止案内が出る");
            assertTrue(downloadResp.getHeaders().getContentType() == null
                            || !"application".equals(downloadResp.getHeaders().getContentType().getType()),
                    "安全停止時はxlsxが返されてはならない");

            // /export/year/preview
            ResponseEntity<String> previewResp = restTemplate.postForEntity(
                    "http://localhost:" + port + "/export/year/preview",
                    new HttpEntity<>(downloadForm, headers), String.class);
            assertEquals(HttpStatus.OK, previewResp.getStatusCode(), "/export/year/previewはHTTP 500にならない");
            assertTrue(previewResp.getBody() != null && previewResp.getBody().contains("様式2-3"),
                    "/export/year/previewの最終画面に様式2-3の安全停止案内が出る");
        } finally {
            deleteProject(projectId);
        }
    }

    @Test
    void f23_2_allocationOnly_evenWhenFilteredToOtherBudgetType_stillSafelyStops() throws Exception {
        ensureActiveUser();
        int year = fiscalYear();
        Integer trainingProjectId = null;
        try {
            // 区分3の活動は存在させず、同年度に内示額だけを登録する。
            upsertAllocation(year, 3, "成年男子", 50000L);
            // 区分1の絞り込みフィルタが空にならないよう、区分1側にも実在の活動を1件用意する
            // （既知4区分内の「成年男子」で、様式2-3側も非例示行があるため、それ自体は停止要因にならない）。
            trainingProjectId = insertProject(1, "強化練習", "NG39_F23-2_区分1会場", "成年男子", 3000);

            // 区分1(選手強化費)に絞り込んでも、年度全体のふるさと内示額が対象に含まれるため停止する。
            MultiValueMap<String, String> filteredForm = buildYearForm(year, "filtered", 1);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<String> filteredResp = restTemplate.postForEntity(
                    "http://localhost:" + port + "/export/year/download",
                    new HttpEntity<>(filteredForm, headers), String.class);
            assertEquals(HttpStatus.OK, filteredResp.getStatusCode());
            assertTrue(filteredResp.getBody() != null && filteredResp.getBody().contains("様式2-3"),
                    "区分1絞り込みでも同年度のふるさと内示額が原因で安全停止しなければならない");

            // all_yearでも同様に停止する。
            MultiValueMap<String, String> allYearForm = buildYearForm(year, "all_year", null);
            ResponseEntity<String> allYearResp = restTemplate.postForEntity(
                    "http://localhost:" + port + "/export/year/download",
                    new HttpEntity<>(allYearForm, headers), String.class);
            assertEquals(HttpStatus.OK, allYearResp.getStatusCode());
            assertTrue(allYearResp.getBody() != null && allYearResp.getBody().contains("様式2-3"),
                    "all_yearでも同年度のふるさと内示額が原因で安全停止しなければならない");
        } finally {
            upsertAllocation(year, 3, "成年男子", 0L);
            deleteProject(trainingProjectId);
        }
    }

    @Test
    void f23_3_multipleCategories_collectedIntoOneExceptionNotPerRowImmediate() {
        int year = fiscalYear();
        Integer projectId1 = null;
        Integer projectId2 = null;
        try {
            projectId1 = insertFurusatoProject("NG39_F23-3_複数種別会場1", "成年男子", 5000);
            projectId2 = insertFurusatoProject("NG39_F23-3_複数種別会場2", "少年女子", 6000);

            List<Integer> ids = new ArrayList<>();
            ids.add(projectId1);
            ids.add(projectId2);

            ExcelExportService.Form23UnsupportedSectionException ex = assertThrows(
                    ExcelExportService.Form23UnsupportedSectionException.class,
                    () -> excelExportService.preflightForm23Compatibility(year, ids),
                    "複数種別はいずれも例示行しかないため、1回の例外にまとめて検出されなければならない");

            assertEquals(2, ex.getItems().size(), "成年男子・少年女子の両方が1回のpreflightで漏れなく検出される");
            boolean hasMale = ex.getItems().stream().anyMatch(i -> "成年男子".equals(i.getTargetCategory()));
            boolean hasFemale = ex.getItems().stream().anyMatch(i -> "少年女子".equals(i.getTargetCategory()));
            assertTrue(hasMale && hasFemale, "両カテゴリが漏れなく検出される");
        } finally {
            deleteProject(projectId1);
            deleteProject(projectId2);
        }
    }

    @Test
    void f23_4_zeroAmount_notStopped_normalOutputSucceeds() throws Exception {
        ensureActiveUser();
        int year = fiscalYear();
        Integer projectId = null;
        try {
            // 決算0円・内示未登録のふるさと活動は、様式2-3の対象外（既存契約どおり）であり停止しない。
            projectId = insertFurusatoProject("NG39_F23-4_金額0会場", "成年男子", 0);

            MultiValueMap<String, String> form = buildYearForm(year, "filtered", 3);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            ResponseEntity<byte[]> resp = restTemplate.postForEntity(
                    "http://localhost:" + port + "/export/year/download",
                    new HttpEntity<>(form, headers), byte[].class);
            assertEquals(HttpStatus.OK, resp.getStatusCode());
            assertNotNull(resp.getHeaders().getContentType());
            assertTrue(resp.getHeaders().getContentType().toString().contains("spreadsheetml"),
                    "金額0円のふるさと活動は停止せず、通常どおりxlsxが出力されなければならない");
            assertNotNull(resp.getBody());
            assertTrue(resp.getBody().length > 0);
        } finally {
            deleteProject(projectId);
        }
    }

    @Test
    void f23_5_normalPerActivityOutputs_notAffected_becauseNoForm23() throws Exception {
        ensureActiveUser();
        Integer projectId = null;
        try {
            // 決算>0のふるさと活動だが、様式2-3を含まない通常出力(2-4単体)は影響を受けない。
            projectId = insertFurusatoProject("NG39_F23-5_通常出力会場", "成年男子", 9720);

            String url = "http://localhost:" + port + "/activity/" + projectId + "/export?form=2-4";
            ResponseEntity<byte[]> resp = restTemplate.getForEntity(url, byte[].class);
            assertEquals(HttpStatus.OK, resp.getStatusCode(), "様式2-3を含まない通常出力(2-4)は安全停止の影響を受けない");
            assertNotNull(resp.getHeaders().getContentType());
            assertTrue(resp.getHeaders().getContentType().toString().contains("spreadsheetml"));
        } finally {
            deleteProject(projectId);
        }
    }

    @Test
    void f23_6_redirectUrlContainsNoBusinessData_andServiceThrowsTypedException() throws Exception {
        ensureActiveUser();
        int year = fiscalYear();
        Integer projectId = null;
        try {
            projectId = insertFurusatoProject("NG39_F23-6_URL安全性会場", "成年男子", 9720);

            MultiValueMap<String, String> form = buildYearForm(year, "filtered", 3);
            // リダイレクトを追従させず、Locationヘッダ自体を検査する（java.net.http.HttpClientで直接送信）。
            StringBuilder body = new StringBuilder();
            for (String key : form.keySet()) {
                for (String v : form.get(key)) {
                    if (body.length() > 0) body.append('&');
                    body.append(java.net.URLEncoder.encode(key, "UTF-8")).append('=')
                            .append(java.net.URLEncoder.encode(v, "UTF-8"));
                }
            }
            java.net.http.HttpClient noRedirectClient = java.net.http.HttpClient.newBuilder()
                    .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build();
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create("http://localhost:" + port + "/export/year/download"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
            java.net.http.HttpResponse<String> resp = noRedirectClient.send(request,
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(302, resp.statusCode());
            String location = resp.headers().firstValue("Location").orElse("");
            assertFalse(location.contains("成年男子"), "リダイレクトURLに種別名を含めてはならない: " + location);
            assertFalse(location.contains("訪問"), "リダイレクトURLに活動名を含めてはならない: " + location);
            assertFalse(location.contains("9720"), "リダイレクトURLに金額を含めてはならない: " + location);
            assertTrue(location.contains("form23_unsupported"), "固定エラーコードのみ付与される: " + location);

            // Service直接呼び出しでも、広いIllegalStateExceptionではなく専用例外で安全停止する。
            List<Integer> ids = List.of(projectId);
            assertThrows(ExcelExportService.Form23UnsupportedSectionException.class,
                    () -> excelExportService.preflightForm23Compatibility(year, ids));
        } finally {
            deleteProject(projectId);
        }
    }

    private MultiValueMap<String, String> buildYearForm(int year, String scope, Integer budgetTypeId) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("year", String.valueOf(year));
        form.add("scope", scope);
        if (budgetTypeId != null) form.add("budgetTypeId", String.valueOf(budgetTypeId));
        form.add("submitYear", "8");
        form.add("submitMonth", "1");
        form.add("submitDay", "1");
        form.add("organizationNamePart1", "検証");
        form.add("organizationNamePart2", "連盟");
        form.add("representativeTitleAndName", "会長　検証太郎");
        return form;
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
