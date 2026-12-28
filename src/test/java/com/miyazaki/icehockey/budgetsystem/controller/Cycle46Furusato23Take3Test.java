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
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Dex(P4) Take2差し戻し（`docs/handoff/P4_Rollback/cycle_46_furusato_form23_take2.md`）NG-43〜44対応。
 * NG-45（snapshot実測）は{@code Cycle46Furusato23ConcurrencyTest}へ追加。
 * 既存DB・volume・backupsへの接続・読取は一切行わない（使い捨て隔離DBコンテナのみ）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class Cycle46Furusato23Take3Test {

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
        userForm.add("name", "NG43_44検証担当");
        userForm.add("phoneNumber", "0000000000");
        HttpHeaders userHeaders = new HttpHeaders();
        userHeaders.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        restTemplate.postForEntity("http://localhost:" + port + "/users/new",
                new HttpEntity<>(userForm, userHeaders), String.class);
        return userSettingService.getActiveUserId();
    }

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
            member.setName("NG43_44検証選手_" + venue);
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

    private void deleteProject(Integer projectId) {
        if (projectId == null) return;
        runInNewTransaction(() -> { projectMapper.delete(projectId); return null; });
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

    // ===== NG-43: 未知種別の部分一致による誤分類 =====

    @Test
    void ng43_unknownCategory_partialSubstringOfKnownCategory_isNotSilentlyMappedToKnownRow() {
        int year = fiscalYear();
        Integer projectId = null;
        try {
            // 「男子」は「成年男子」「少年男子」の部分文字列になっている典型的な危険ケース。
            projectId = insertProject(1, "強化練習", "NG43_部分一致会場", "男子", 5000);
            List<Integer> ids = List.of(projectId);

            ExcelExportService.Form23UnsupportedSectionException ex = assertThrows(
                    ExcelExportService.Form23UnsupportedSectionException.class,
                    () -> excelExportService.preflightForm23Compatibility(year, ids),
                    "未知種別「男子」は既知区分へ部分一致で誤って寄せられず、未対応として検出されなければならない");
            assertEquals(1, ex.getItems().size());
            assertEquals("男子", ex.getItems().get(0).getTargetCategory(),
                    "検出された種別名はそのまま「男子」であり、「成年男子」等へ書き換えられていない");
        } finally {
            deleteProject(projectId);
        }
    }

    @Test
    void ng43_unknownCategory_withDecoration_stillNotMatched_evenThoughKnownCategoryDecorationWould() {
        int year = fiscalYear();
        Integer projectId = null;
        try {
            // 前後に空白を付与した未知種別。既知区分なら表記ゆれとして救済される想定の形だが、
            // 未知種別はそもそも救済対象ではないため、空白除去後の完全一致が得られない限り停止する。
            projectId = insertProject(1, "強化練習", "NG43_装飾未知会場", "　男子　", 6000);
            List<Integer> ids = List.of(projectId);

            assertThrows(ExcelExportService.Form23UnsupportedSectionException.class,
                    () -> excelExportService.preflightForm23Compatibility(year, ids),
                    "前後装飾付きの未知種別も、既知区分への部分一致で救済されてはならない");
        } finally {
            deleteProject(projectId);
        }
    }

    @Test
    void ng43_unsetOrBlankCategory_safelyStops_notMatchedToAnyKnownRow() {
        int year = fiscalYear();
        Integer nullCategoryProjectId = null;
        try {
            nullCategoryProjectId = insertProject(3, "訪問", "NG43_未設定会場", null, 4500);
            List<Integer> ids = List.of(nullCategoryProjectId);

            ExcelExportService.Form23UnsupportedSectionException ex = assertThrows(
                    ExcelExportService.Form23UnsupportedSectionException.class,
                    () -> excelExportService.preflightForm23Compatibility(year, ids));
            assertEquals("(未設定)", ex.getItems().get(0).getTargetCategory());
        } finally {
            deleteProject(nullCategoryProjectId);
        }
    }

    @Test
    void ng43_knownCategories_stillResolveCorrectly_regressionCheck() {
        int year = fiscalYear();
        Integer maleProjectId = null;
        Integer femaleProjectId = null;
        try {
            // 既知4区分のうち2つで、決算額のみ・内示額のみを組み合わせても、通常どおり解決できる
            // （未知種別フィルタの撤廃・findCategoryRowの既知限定フォールバックが、既存の正常系を壊していないことの回帰確認）。
            maleProjectId = insertProject(1, "強化練習", "NG43_既知男子会場", "成年男子", 3000);
            upsertAllocation(year, 1, "成年女子", 40000L);

            List<Integer> ids = List.of(maleProjectId);
            // 区分1・成年男子の決算額と、区分1・成年女子の内示額（年度全体判定）は両方とも
            // 既知区分であり、様式2-3の訓練セクションに非例示行が存在するため停止しない。
            excelExportService.preflightForm23Compatibility(year, ids); // 例外が出ないこと自体が確認

            femaleProjectId = insertProject(1, "強化練習", "NG43_既知女子会場", "成年女子", 2000);
            List<Integer> idsBoth = List.of(maleProjectId, femaleProjectId);
            excelExportService.preflightForm23Compatibility(year, idsBoth);
        } finally {
            deleteProject(maleProjectId);
            deleteProject(femaleProjectId);
            upsertAllocation(year, 1, "成年女子", 0L);
        }
    }

    // ===== NG-44: URLへの業務値混入・レスポンスヘッダの取り消し =====

    @Test
    void ng44_redirectUrl_containsNoBusinessData_andFilterIsPreservedViaFlash_forFilteredPreview() throws Exception {
        ensureActiveUser();
        int year = fiscalYear();
        Integer projectId = null;
        try {
            // 既知カテゴリ(成年男子)・区分3(ふるさと)で、原本に非例示行が無いため必ず安全停止する。
            projectId = insertProject(3, "訪問", "NG44_URL安全性会場", "成年男子", 9720);

            MultiValueMap<String, String> form = buildYearForm(year, "filtered", 3, "成年男子");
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
            assertFalse(location.contains("成年男子"), "NG-44: リダイレクトURLに種別名を含めてはならない: " + location);
            assertFalse(location.contains("訪問"), "リダイレクトURLに活動名を含めてはならない: " + location);
            assertFalse(location.contains("9720"), "リダイレクトURLに金額を含めてはならない: " + location);
            assertFalse(location.contains("検証連盟"), "リダイレクトURLに団体名を含めてはならない: " + location);
            assertFalse(location.contains("検証太郎"), "リダイレクトURLに代表者名を含めてはならない: " + location);
            assertTrue(location.contains("form23_unsupported"), "固定エラーコードのみ付与される: " + location);
            assertTrue(location.contains("budgetTypeId=3"), "業務値ではない絞り込み条件(budgetTypeId)は維持される: " + location);

            // Set-Cookie（セッション、flash保持用）を取り出し、GETへ引き継ぐ。
            String cookie = resp.headers().firstValue("Set-Cookie").map(c -> c.split(";", 2)[0]).orElse(null);
            assertNotNull(cookie, "flash属性保持のためセッションCookieが発行されるはず");

            String redirectUrl = location.startsWith("http") ? location : ("http://localhost:" + port + location);
            java.net.http.HttpRequest followUp = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(redirectUrl))
                    .header("Cookie", cookie)
                    .GET().build();
            java.net.http.HttpResponse<String> page = noRedirectClient.send(followUp,
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, page.statusCode());
            String html = page.body();
            assertTrue(html.contains("様式2-3"), "flash経由で遷移した画面にも安全停止案内が表示される");
            assertTrue(html.contains("成年男子"), "flashから復元された種別名が画面上には表示される（URLには出ない）: 本文に含まれるはず");
            assertTrue(html.contains("value=\"成年男子\" selected=\"selected\""),
                    "種別の絞り込みドロップダウンにflashから復元した選択状態が反映される（入力保持）");
        } finally {
            deleteProject(projectId);
        }
    }

    @Test
    void ng44_lateException_afterHeadersSet_responseIsResetBeforeRedirect_realHttpRaceViaTestHook() throws Exception {
        ensureActiveUser();
        int year = fiscalYear();
        Integer projectId = null;
        try {
            // 早期(Controller)preflight通過時点ではクリーンなデータにする（区分1・成年男子・決算額のみ、
            // 対応する内示額なし → 正常ケース）。
            projectId = insertProject(1, "強化練習", "NG44_レース検証会場", "成年男子", 3000);

            CountDownLatch hookReached = new CountDownLatch(1);
            CountDownLatch releaseHook = new CountDownLatch(1);
            ExcelExportService.NG_40_TEST_HOOK = () -> {
                hookReached.countDown();
                try {
                    releaseHook.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            };

            MultiValueMap<String, String> form = buildYearForm(year, "filtered", 1, "成年男子");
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

            ExecutorService executor = Executors.newSingleThreadExecutor();
            java.net.http.HttpResponse<byte[]> resp;
            try {
                Future<java.net.http.HttpResponse<byte[]>> future = executor.submit(
                        () -> noRedirectClient.send(request, java.net.http.HttpResponse.BodyHandlers.ofByteArray()));

                assertTrue(hookReached.await(10, TimeUnit.SECONDS),
                        "Controller早期preflight通過後、Service内部最終防御の直前に置かれたテストフックが呼ばれるはず");

                // 早期preflight通過「後」・Service内部最終防御「前」に、同年度・同区分・同種別の
                // 内示額を別物理トランザクションでコミットする（原本に非例示行が無いふるさと区分と違い、
                // 区分1は既知区分の正常範囲内なので、内示額だけでは安全停止の原因にならない。代わりに
                // 同じ既知カテゴリで区分3(ふるさと)の内示額を追加し、確実にService内部最終防御でのみ
                // 検出される問題を作る）。
                runInNewTransaction(() -> {
                    BudgetAllocation allocation = new BudgetAllocation();
                    allocation.setFiscalYear(year);
                    allocation.setBudgetTypeId(3);
                    allocation.setTargetCategory("成年男子");
                    allocation.setAllocatedAmount(60000L);
                    budgetAllocationMapper.upsert(allocation);
                    return null;
                });

                releaseHook.countDown();
                resp = future.get(15, TimeUnit.SECONDS);
            } finally {
                executor.shutdownNow();
                ExcelExportService.NG_40_TEST_HOOK = () -> { };
                upsertAllocation(year, 3, "成年男子", 0L);
            }

            assertEquals(302, resp.statusCode(), "Service内部最終防御で検出された競合も302の安全なredirectにならなければならない");
            String location = resp.headers().firstValue("Location").orElse("");
            assertTrue(location.contains("form23_unsupported"), "固定エラーコードのみ付与される: " + location);
            assertFalse(location.contains("成年男子"), "リダイレクトURLに種別名を含めてはならない: " + location);

            // NG-44是正: response.reset()により、xlsx用に設定済みだったContent-Type/Content-Dispositionが
            // 確実に取り消され、302レスポンスにxlsxのヘッダやボディが残っていないことを実HTTPで確認する。
            assertTrue(resp.headers().firstValue("Content-Disposition").isEmpty(),
                    "安全停止後の302レスポンスにxlsxのContent-Dispositionが残っていてはならない");
            java.util.Optional<String> contentType = resp.headers().firstValue("Content-Type");
            assertTrue(contentType.isEmpty() || !contentType.get().contains("spreadsheetml"),
                    "安全停止後の302レスポンスにxlsxのContent-Typeが残っていてはならない: " + contentType);
            assertTrue(resp.body() == null || resp.body().length == 0
                            || new String(resp.body(), java.nio.charset.StandardCharsets.UTF_8).length() < 2000,
                    "安全停止後の302レスポンスに部分的なxlsxバイト列が残っていてはならない");
        } finally {
            deleteProject(projectId);
        }
    }

    private MultiValueMap<String, String> buildYearForm(int year, String scope, Integer budgetTypeId, String targetCategory) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("year", String.valueOf(year));
        form.add("scope", scope);
        if (budgetTypeId != null) form.add("budgetTypeId", String.valueOf(budgetTypeId));
        if (targetCategory != null) form.add("targetCategory", targetCategory);
        form.add("submitYear", "8");
        form.add("submitMonth", "1");
        form.add("submitDay", "1");
        form.add("organizationNamePart1", "検証");
        form.add("organizationNamePart2", "検証連盟");
        form.add("representativeTitleAndName", "会長　検証太郎");
        return form;
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }
}
