package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.MemberMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.RouteMasterMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetType;
import com.miyazaki.icehockey.budgetsystem.service.ExcelExportService;
import com.miyazaki.icehockey.budgetsystem.service.InvalidTransportRateException;
import com.miyazaki.icehockey.budgetsystem.service.ProjectService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Cycle 38: 新規活動の予算区分制限（選手強化費のみ）と、ガソリン単価の入力検証・既定値表示を
 * DB接続なしで検証する。実際のExcel帳票・DB保存はProjectServiceのモックで代替する。
 */
@WebMvcTest(ActivityController.class)
class ActivityControllerCycle38GasolineAndBudgetRestrictionTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private ProjectMapper projectMapper;
    @MockitoBean private BudgetTypeMapper budgetTypeMapper;
    @MockitoBean private MemberMapper memberMapper;
    @MockitoBean private ProjectParticipantMapper participantMapper;
    @MockitoBean private ExpenseMapper expenseMapper;
    @MockitoBean private ProjectSummaryExpenseMapper summaryMapper;
    @MockitoBean private ProjectService projectService;
    @MockitoBean private ExcelExportService excelExportService;
    @MockitoBean private RouteMasterMapper routeMasterMapper;
    @MockitoBean private UserSettingService userSettingService;

    private static BudgetType type(int id, String name) {
        BudgetType bt = new BudgetType();
        bt.setId(id);
        bt.setName(name);
        return bt;
    }

    // ===== 新規作成画面の選択肢制限 =====

    @SuppressWarnings("unchecked")
    private static List<Integer> idsOf(Object model, String attr) {
        List<BudgetType> list = (List<BudgetType>) ((org.springframework.ui.ModelMap) model).get(attr);
        return list.stream().map(BudgetType::getId).collect(java.util.stream.Collectors.toList());
    }

    @Test
    void newForm_showsOnlyTrainingBudgetType_notTopTeamOrFurusato() throws Exception {
        // Cycle 40 UI物理ロック: 新規活動作成は区分1(選手強化費)だけを候補に表示する。
        // 区分2(トップチーム)・区分3(ふるさと)は今後の新規入力を行わない方針のため除外する。
        when(budgetTypeMapper.findAll()).thenReturn(List.of(
                type(1, "選手強化費"), type(2, "トップチーム活用事業"), type(3, "ふるさと選手活動支援")));
        when(userSettingService.getDefaultTransportRate()).thenReturn(18);

        mockMvc.perform(get("/activity/new"))
                .andExpect(status().isOk())
                .andExpect(result -> org.junit.jupiter.api.Assertions.assertEquals(
                        List.of(1), idsOf(result.getModelAndView().getModel(), "budgetTypes")));
    }

    @Test
    void newForm_transportRateInput_usesSameOneClickSpinnerAsOtherCostFields() throws Exception {
        // Cycle 38 Take2 NG-2: 交通費単価は既存の金額欄（cost-input + openDigitSpinner）と
        // 同じワンクリック操作でなければならない。新しい別スピナーを作らないこと。
        when(budgetTypeMapper.findAll()).thenReturn(List.of(type(1, "選手強化費")));
        when(userSettingService.getDefaultTransportRate()).thenReturn(18);

        mockMvc.perform(get("/activity/new"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString(
                                "id=\"transportRate\" name=\"transportRate\" class=\"form-control form-control-sm text-end cost-input\"")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("value=\"18\"")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString(
                                "oninput=\"recalculateTransportCosts()\" onclick=\"openDigitSpinner(this)\" onfocus=\"openDigitSpinner(this)\"")));
    }

    @Test
    void editForm_showsAllBudgetTypes_existingRegionPreserved() throws Exception {
        com.miyazaki.icehockey.budgetsystem.model.Project existing = new com.miyazaki.icehockey.budgetsystem.model.Project();
        existing.setId(99);
        existing.setBudgetTypeId(2);
        when(projectMapper.findById(99)).thenReturn(existing);
        when(budgetTypeMapper.findAll()).thenReturn(List.of(
                type(1, "選手強化費"), type(2, "トップチーム活用事業"), type(3, "ふるさと選手活動支援")));
        when(summaryMapper.findByProjectId(99)).thenReturn(null);
        when(participantMapper.findByProjectId(99)).thenReturn(List.of());
        when(userSettingService.getDefaultTransportRate()).thenReturn(18);

        mockMvc.perform(get("/activity/99/edit"))
                .andExpect(status().isOk())
                .andExpect(result -> org.junit.jupiter.api.Assertions.assertEquals(
                        List.of(1, 2, 3), idsOf(result.getModelAndView().getModel(), "budgetTypes")));
    }

    // ===== 保存時のサーバー側多層防御 =====

    @Test
    void save_newActivity_budgetType2_rejectedBeforeServiceCall() throws Exception {
        // Dex(P4) NG-5: バリデーション失敗時は/activityへredirectして入力を失わせず、
        // 同じ画面(activity/form)を200 OKで再表示しエラーメッセージを示す。
        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "2")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/form"))
                .andExpect(model().attributeExists("saveErrorMessage"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_existingActivity_budgetType2_sameRegion_stillAllowed_serviceCalled() throws Exception {
        // Cycle 40: 既存活動は「元の区分と同じ」場合のみ保存できる。DB上の既存区分をProjectMapperで
        // 照合するため、既存活動が区分2であることをモックしておく。
        com.miyazaki.icehockey.budgetsystem.model.Project existing = new com.miyazaki.icehockey.budgetsystem.model.Project();
        existing.setId(5);
        existing.setBudgetTypeId(2);
        when(projectMapper.findById(5)).thenReturn(existing);

        mockMvc.perform(post("/activity/save")
                        .param("project.id", "5")
                        .param("project.budgetTypeId", "2")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().is3xxRedirection());

        verify(projectService).saveProject(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void save_existingActivity_budgetType3_sameRegion_stillAllowed_serviceCalled() throws Exception {
        // Cycle 40 Take2 P4差し戻しNG-1: 既存ID3(ふるさと)は画面でdisabled select+hidden inputへ
        // 変わるため、hidden input経由でも従来どおり同一区分の値が送信され保存できることを確認する。
        // ID2の同種テスト(直上)だけでは、ふるさと固有の画面切替経路を検証できていなかった。
        com.miyazaki.icehockey.budgetsystem.model.Project existing = new com.miyazaki.icehockey.budgetsystem.model.Project();
        existing.setId(7);
        existing.setBudgetTypeId(3);
        when(projectMapper.findById(7)).thenReturn(existing);

        mockMvc.perform(post("/activity/save")
                        .param("project.id", "7")
                        .param("project.budgetTypeId", "3")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "訪問")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().is3xxRedirection());

        verify(projectService).saveProject(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void save_existingActivity_budgetTypeChanged_rejectedBeforeServiceCall() throws Exception {
        // Cycle 40 NG-3受入確認: 既存ID2/3を別区分としてPOST（改ざん、または万一UIロックをすり抜けた
        // ケース）すると、DB上の既存区分と一致しないため保存前に安全停止する。
        com.miyazaki.icehockey.budgetsystem.model.Project existing = new com.miyazaki.icehockey.budgetsystem.model.Project();
        existing.setId(6);
        existing.setBudgetTypeId(3);
        when(projectMapper.findById(6)).thenReturn(existing);

        mockMvc.perform(post("/activity/save")
                        .param("project.id", "6")
                        .param("project.budgetTypeId", "1")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/form"))
                .andExpect(model().attributeExists("saveErrorMessage"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_existingActivity_notFound_rejectedBeforeServiceCall() throws Exception {
        // projectMapper.findById未スタブ = null。存在しないIDでの改ざんPOSTも安全停止する。
        mockMvc.perform(post("/activity/save")
                        .param("project.id", "999")
                        .param("project.budgetTypeId", "1")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/form"))
                .andExpect(model().attributeExists("saveErrorMessage"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_invalidTransportRate_rollbackException_redirectsWithError() throws Exception {
        doThrow(new InvalidTransportRateException("out of range"))
                .when(projectService).saveProject(any(), any(), any(), any(), any(), any(), any(), any());

        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "1")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "0"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/form"))
                .andExpect(model().attributeExists("saveErrorMessage"));
    }

    @Test
    void save_newActivity_budgetTypeUnset_rejectedBeforeServiceCall() throws Exception {
        // Cycle 38 Take2 NG-1: budgetTypeIdを送らない改ざんPOST（画面のrequiredをすり抜ける経路）でも
        // null（未設定）の新規活動が保存されてはならない。「1のみ許可」であり、未設定も拒否対象。
        mockMvc.perform(post("/activity/save")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/form"))
                .andExpect(model().attributeExists("saveErrorMessage"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_newActivity_budgetType3_rejectedBeforeServiceCall() throws Exception {
        // Cycle 40 UI物理ロック: Cycle39で許可していた区分3(ふるさと)の新規作成を、今後の新規入力を
        // 行わない方針に合わせて拒否へ置換する（P2指示: Cycle39の新規許可テストを拒否テストへ置換）。
        // 事業名が正式名(訪問)であっても、区分3自体が新規では常に拒否される。
        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "3")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "訪問")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().isOk())
                .andExpect(view().name("activity/form"))
                .andExpect(model().attributeExists("saveErrorMessage"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_newActivity_budgetType1_allowed_serviceCalled() throws Exception {
        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "1")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().is3xxRedirection());

        verify(projectService).saveProject(any(), any(), any(), any(), any(), any(), any(), any());
    }

    // ===== Cycle 40 Take2 P4差し戻しNG-2: UIロックの実レンダリング検証 =====
    // ModelのbudgetTypesやController redirectだけでなく、Thymeleafが実際に出すHTMLを検証する。
    // readonlyとdisabledの取り違えを確実に検出できるよう、対象タグだけを正規表現で抜き出して確認する。

    private void stubEditForm(int id, int budgetTypeId, Integer rentalCost, Integer compensationCost) {
        com.miyazaki.icehockey.budgetsystem.model.Project existing = new com.miyazaki.icehockey.budgetsystem.model.Project();
        existing.setId(id);
        existing.setBudgetTypeId(budgetTypeId);
        existing.setName("強化練習");
        existing.setTargetCategory("成年男子");
        existing.setEventDate(java.time.LocalDate.of(2026, 5, 1));
        when(projectMapper.findById(id)).thenReturn(existing);

        com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense summary =
                new com.miyazaki.icehockey.budgetsystem.model.ProjectSummaryExpense();
        summary.setRentalCost(rentalCost);
        summary.setCompensationCost(compensationCost);
        when(summaryMapper.findByProjectId(id)).thenReturn(summary);

        when(participantMapper.findByProjectId(id)).thenReturn(List.of());
        when(budgetTypeMapper.findAll()).thenReturn(List.of(
                type(1, "選手強化費"), type(2, "トップチーム活用事業"), type(3, "ふるさと選手活動支援")));
        when(memberMapper.findAll()).thenReturn(List.of());
        when(userSettingService.getDefaultTransportRate()).thenReturn(18);
    }

    /** htmlから `<tag ... id="targetId" ...>` の開始タグ全体だけを抜き出す（属性順に依存しない部分一致検査用） */
    private String extractTagById(String html, String targetId) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<[a-zA-Z]+[^>]*\\bid=\"" + targetId + "\"[^>]*>")
                .matcher(html);
        org.junit.jupiter.api.Assertions.assertTrue(m.find(), "id=\"" + targetId + "\" を持つタグが見つからない");
        return m.group();
    }

    /** htmlから `<input type="hidden" ... name="targetName" ...>` を全て抜き出す */
    private java.util.List<String> extractHiddenInputsByName(String html, String targetName) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<input[^>]*type=\"hidden\"[^>]*name=\"" + targetName + "\"[^>]*>")
                .matcher(html);
        java.util.List<String> out = new java.util.ArrayList<>();
        while (m.find()) out.add(m.group());
        return out;
    }

    @Test
    void editForm_existingFurusatoWithLockedCosts_rendersReadonlyHiddenInputAndClearButton() throws Exception {
        stubEditForm(101, 3, 500, 0); // 借用料500円・報償費0円 -> 非0が1件あるのでボタンが出るはず

        String html = mockMvc.perform(get("/activity/101/edit"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // hidden inputでproject.budgetTypeId=3が送信されること（表示用selectはPOSTされないため必須）
        java.util.List<String> hiddenBudgetType = extractHiddenInputsByName(html, "project.budgetTypeId");
        org.junit.jupiter.api.Assertions.assertEquals(1, hiddenBudgetType.size(), "hidden inputはちょうど1個のはず: " + hiddenBudgetType);
        org.junit.jupiter.api.Assertions.assertTrue(hiddenBudgetType.get(0).contains("value=\"3\""),
                "hidden inputの値は3のはず: " + hiddenBudgetType.get(0));

        // 表示用selectはdisabledで、name属性を持たない（POSTされない）こと
        String select = extractTagById(html, "budgetTypeSelect");
        org.junit.jupiter.api.Assertions.assertTrue(select.contains("disabled"), "budgetTypeSelectはdisabledのはず: " + select);
        org.junit.jupiter.api.Assertions.assertFalse(select.contains("name=\"project.budgetTypeId\""),
                "disabled時のselectはname属性を持たないはず（POSTされてはならない）: " + select);

        // 借用料・報償費はreadonlyであり、disabledではないこと（disabledだと既存値がPOSTされない）
        String rental = extractTagById(html, "rentalCostInput");
        org.junit.jupiter.api.Assertions.assertTrue(rental.contains("readonly"), "rentalCostInputはreadonlyのはず: " + rental);
        org.junit.jupiter.api.Assertions.assertFalse(rental.contains("disabled"), "rentalCostInputはdisabledであってはならない: " + rental);

        String compensation = extractTagById(html, "compensationCostInput");
        org.junit.jupiter.api.Assertions.assertTrue(compensation.contains("readonly"), "compensationCostInputはreadonlyのはず: " + compensation);
        org.junit.jupiter.api.Assertions.assertFalse(compensation.contains("disabled"), "compensationCostInputはdisabledであってはならない: " + compensation);

        // ふるさと向け説明文と「借用料・報償費を0円にする」ボタンが出ること
        org.junit.jupiter.api.Assertions.assertTrue(html.contains("ふるさとは今後の新規入力では使用しません"),
                "ふるさと向け説明文が表示されるはず");
        org.junit.jupiter.api.Assertions.assertTrue(html.contains("借用料・報償費を0円にする"),
                "0円化ボタンが表示されるはず（非0の費目があるため）");

        // トップチーム警告は表示されないこと
        org.junit.jupiter.api.Assertions.assertFalse(html.contains("トップチームは新書式に対応していないため"),
                "ふるさとの編集画面にトップチーム警告が出てはならない");
    }

    @Test
    void editForm_existingFurusatoWithZeroCosts_showsExplanationWithoutClearButton() throws Exception {
        stubEditForm(102, 3, 0, 0); // 借用料・報償費とも0 -> ボタンは出ないはず

        String html = mockMvc.perform(get("/activity/102/edit"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        org.junit.jupiter.api.Assertions.assertTrue(html.contains("ふるさとは今後の新規入力では使用しません"),
                "値が0でも、ふるさと向け説明文自体は表示されるはず");
        org.junit.jupiter.api.Assertions.assertFalse(html.contains("借用料・報償費を0円にする"),
                "値がすでに0のときは0円化ボタンを表示しないはず");
    }

    @Test
    void editForm_existingTopTeam_rendersHiddenInputAndWarningNotReadonlyOrClearButton() throws Exception {
        stubEditForm(103, 2, 0, 0);

        String html = mockMvc.perform(get("/activity/103/edit"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        java.util.List<String> hiddenBudgetType = extractHiddenInputsByName(html, "project.budgetTypeId");
        org.junit.jupiter.api.Assertions.assertEquals(1, hiddenBudgetType.size());
        org.junit.jupiter.api.Assertions.assertTrue(hiddenBudgetType.get(0).contains("value=\"2\""));

        String select = extractTagById(html, "budgetTypeSelect");
        org.junit.jupiter.api.Assertions.assertTrue(select.contains("disabled"), "budgetTypeSelectはdisabledのはず: " + select);

        org.junit.jupiter.api.Assertions.assertTrue(html.contains("トップチームは新書式に対応していないため、Excelへの自動出力・印刷はできません。過去データの確認用として表示しています。"),
                "指定のトップチーム警告文が表示されるはず");

        // トップチームには借用料・報償費のreadonly化・0円化ボタン・ふるさと説明文は出ない
        org.junit.jupiter.api.Assertions.assertFalse(html.contains("借用料・報償費を0円にする"));
        org.junit.jupiter.api.Assertions.assertFalse(html.contains("ふるさとは今後の新規入力では使用しません"));
        String rental = extractTagById(html, "rentalCostInput");
        org.junit.jupiter.api.Assertions.assertFalse(rental.contains("readonly"), "トップチームのrentalCostInputはreadonlyであってはならない: " + rental);
    }

    @Test
    void editForm_existingTraining_showsNoWarningNoReadonlyNoClearButton_selectRemainsEditable() throws Exception {
        stubEditForm(104, 1, 0, 0);

        String html = mockMvc.perform(get("/activity/104/edit"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 区分1はロック対象外: 表示用selectはname属性を持つ通常のselectのまま、hidden inputは出ない
        String select = extractTagById(html, "budgetTypeSelect");
        org.junit.jupiter.api.Assertions.assertTrue(select.contains("name=\"project.budgetTypeId\""),
                "区分1の既存活動は通常どおり編集可能なselectのはず: " + select);
        org.junit.jupiter.api.Assertions.assertFalse(select.contains("disabled"), "区分1のselectはdisabledであってはならない: " + select);
        org.junit.jupiter.api.Assertions.assertTrue(extractHiddenInputsByName(html, "project.budgetTypeId").isEmpty(),
                "区分1の編集画面にhidden inputは不要のはず");

        org.junit.jupiter.api.Assertions.assertFalse(html.contains("トップチームは新書式に対応していないため"));
        org.junit.jupiter.api.Assertions.assertFalse(html.contains("ふるさとは今後の新規入力では使用しません"));
        org.junit.jupiter.api.Assertions.assertFalse(html.contains("借用料・報償費を0円にする"));

        String rental = extractTagById(html, "rentalCostInput");
        org.junit.jupiter.api.Assertions.assertFalse(rental.contains("readonly"), "区分1のrentalCostInputはreadonlyであってはならない: " + rental);
    }
}
