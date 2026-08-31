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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
    void newForm_showsTrainingAndFurusatoBudgetTypes_notTopTeam() throws Exception {
        // Cycle 39: 新規活動作成は区分1(選手強化費)に加え区分3(ふるさと選手活動支援)も許可する。
        // 区分2(トップチーム活用事業)は様式2-4の専用書式が未対応のため、引き続き新規作成の候補から除外する。
        when(budgetTypeMapper.findAll()).thenReturn(List.of(
                type(1, "選手強化費"), type(2, "トップチーム活用事業"), type(3, "ふるさと選手活動支援")));
        when(userSettingService.getDefaultTransportRate()).thenReturn(18);

        mockMvc.perform(get("/activity/new"))
                .andExpect(status().isOk())
                .andExpect(result -> org.junit.jupiter.api.Assertions.assertEquals(
                        List.of(1, 3), idsOf(result.getModelAndView().getModel(), "budgetTypes")));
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
        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "2")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=budget_type_restricted"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_existingActivity_budgetType2_stillAllowed_serviceCalled() throws Exception {
        mockMvc.perform(post("/activity/save")
                        .param("project.id", "5")
                        .param("project.budgetTypeId", "2")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().is3xxRedirection());

        verify(projectService).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_invalidTransportRate_rollbackException_redirectsWithError() throws Exception {
        doThrow(new InvalidTransportRateException("out of range"))
                .when(projectService).saveProject(any(), any(), any(), any(), any());

        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "1")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "強化練習")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=invalid_transport_rate"));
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
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=budget_type_restricted"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_newActivity_budgetType3_officialName_allowed_serviceCalled() throws Exception {
        // Cycle 39: 区分3(ふるさと)の新規活動作成は許可する（区分別正式名の場合のみ）。
        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "3")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "訪問")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().is3xxRedirection());

        verify(projectService).saveProject(any(), any(), any(), any(), any());
    }

    @Test
    void save_newActivity_budgetType3_nonOfficialName_rejectedBeforeServiceCall() throws Exception {
        // Cycle 39: 区分3(ふるさと)でも、正式名(強化練習/遠征試合/訪問)以外はサーバー側で拒否する
        // （区分1の正式名である「強化練習」自体はふるさとでも許可されるため、区分1にも3にも
        // 含まれない名称でクライアント側HTML制限を迂回したケースを検証する）。
        mockMvc.perform(post("/activity/save")
                        .param("project.budgetTypeId", "3")
                        .param("project.targetCategory", "成年男子")
                        .param("project.name", "合宿")
                        .param("project.eventDate", "2026-05-01")
                        .param("transportRate", "18"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=non_official_name"));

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

        verify(projectService).saveProject(any(), any(), any(), any(), any());
    }
}
