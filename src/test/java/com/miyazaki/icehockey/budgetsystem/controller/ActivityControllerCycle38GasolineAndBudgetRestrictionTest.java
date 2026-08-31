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

        verify(projectService).saveProject(any(), any(), any(), any(), any());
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
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=budget_type_change_restricted"));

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
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=budget_type_change_restricted"));

        verify(projectService, never()).saveProject(any(), any(), any(), any(), any());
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
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/activity?error=budget_type_restricted"));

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
