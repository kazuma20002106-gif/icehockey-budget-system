package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectParticipantMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectSummaryExpenseMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.BudgetType;
import com.miyazaki.icehockey.budgetsystem.model.Expense;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.ProjectParticipant;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle 33: ダッシュボードの予算「未入力」と「0円登録済み」の区別をDB接続なしで検証する。
 * budget_allocationsに行が無い(=未入力)場合と、行はあるが0円の場合を区別できず
 * 両方とも「0円・残額マイナス」に見えてしまう問題の修正確認。
 */
@WebMvcTest(DashboardController.class)
class DashboardControllerBudgetEnteredTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private ProjectMapper projectMapper;
    @MockitoBean private ProjectParticipantMapper participantMapper;
    @MockitoBean private ExpenseMapper expenseMapper;
    @MockitoBean private ProjectSummaryExpenseMapper summaryMapper;
    @MockitoBean private BudgetAllocationMapper budgetAllocationMapper;
    @MockitoBean private BudgetTypeMapper budgetTypeMapper;
    @MockitoBean private UserSettingService userSettingService;

    @Autowired
    private DashboardController controller;

    private void stubCommon(int year) {
        BudgetType bt1 = new BudgetType();
        bt1.setId(1);
        bt1.setName("選手強化費");
        when(budgetTypeMapper.findAll()).thenReturn(List.of(bt1));
        when(projectMapper.findAll()).thenReturn(List.of());
    }

    private Project stubProjectWithUsage(int id, int year, int budgetTypeId, String category, int transportCost) {
        Project p = new Project();
        p.setId(id);
        p.setBudgetTypeId(budgetTypeId);
        p.setTargetCategory(category);
        p.setEventDate(LocalDate.of(year, 5, 1));
        p.setIsPrinted(false);

        ProjectParticipant part = new ProjectParticipant();
        part.setId(900 + id);
        when(participantMapper.findByProjectId(id)).thenReturn(List.of(part));
        Expense e = new Expense();
        e.setTransportCost(transportCost);
        e.setAccommodationCost(0);
        when(expenseMapper.findByProjectParticipantId(900 + id)).thenReturn(List.of(e));
        when(summaryMapper.findByProjectId(id)).thenReturn(null);
        return p;
    }

    // ===== ケース1: 予算行なし・使用額あり → budgetEntered=false、未入力表示、年度付きリンク =====

    @Test
    void case1_noBudgetRow_withUsage_showsBudgetEnteredFalse() throws Exception {
        int year = 2026;
        stubCommon(year);
        Project p = stubProjectWithUsage(1, year, 1, "成年男子", 5000);
        when(projectMapper.findFiltered(year, null, null, null, null, "all")).thenReturn(List.of(p));
        when(budgetAllocationMapper.findByFiscalYear(year)).thenReturn(List.of()); // 予算行なし

        Model model = new ExtendedModelMap();
        controller.dashboard(year, model);

        @SuppressWarnings("unchecked")
        List<DashboardController.BudgetUsageRow> rows =
                (List<DashboardController.BudgetUsageRow>) model.getAttribute("budgetRows");
        assertEquals(1, rows.size());
        DashboardController.BudgetUsageRow row = rows.get(0);
        assertFalse(row.isBudgetEntered(), "予算行がない場合はbudgetEntered=falseであること");
        assertEquals(5000L, row.getUsedAmount(), "使用額の集計値は現在どおり表示する");
        assertNull(row.getUsageRate(), "未入力時は使用率を計算しない");

        // 画面側の表示・年度付きリンクを確認
        mockMvc.perform(get("/dashboard").param("year", String.valueOf(year)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("未入力")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/budget-allocations?year=" + year)));
    }

    // ===== ケース2: 予算行あり・0円 → budgetEntered=true、0円と既存どおりの残額を表示 =====

    @Test
    void case2_budgetRowZeroYen_showsBudgetEnteredTrueWithZero() throws Exception {
        int year = 2026;
        stubCommon(year);
        Project p = stubProjectWithUsage(2, year, 1, "成年男子", 3000);
        when(projectMapper.findFiltered(year, null, null, null, null, "all")).thenReturn(List.of(p));

        BudgetAllocation zeroAlloc = new BudgetAllocation();
        zeroAlloc.setBudgetTypeId(1);
        zeroAlloc.setTargetCategory("成年男子");
        zeroAlloc.setAllocatedAmount(0L);
        when(budgetAllocationMapper.findByFiscalYear(year)).thenReturn(List.of(zeroAlloc));

        Model model = new ExtendedModelMap();
        controller.dashboard(year, model);

        @SuppressWarnings("unchecked")
        List<DashboardController.BudgetUsageRow> rows =
                (List<DashboardController.BudgetUsageRow>) model.getAttribute("budgetRows");
        assertEquals(1, rows.size());
        DashboardController.BudgetUsageRow row = rows.get(0);
        assertTrue(row.isBudgetEntered(), "0円でも明示登録済みならbudgetEntered=trueであること");
        assertEquals(0L, row.getAllocatedAmount());
        assertEquals(-3000L, row.getRemainingAmount(), "既存どおりの残額計算(0-3000)を維持する");
        assertNull(row.getUsageRate(), "allocated=0は0除算を避けるため使用率なし（従来どおり）");
    }

    // ===== ケース3: 予算行あり・正の金額 → 使用額・予算額・残額・使用率が既存計算と同じ =====

    @Test
    void case3_budgetRowPositiveAmount_calculationsUnchanged() throws Exception {
        int year = 2026;
        stubCommon(year);
        Project p = stubProjectWithUsage(3, year, 1, "成年男子", 4000);
        when(projectMapper.findFiltered(year, null, null, null, null, "all")).thenReturn(List.of(p));

        BudgetAllocation alloc = new BudgetAllocation();
        alloc.setBudgetTypeId(1);
        alloc.setTargetCategory("成年男子");
        alloc.setAllocatedAmount(10000L);
        when(budgetAllocationMapper.findByFiscalYear(year)).thenReturn(List.of(alloc));

        Model model = new ExtendedModelMap();
        controller.dashboard(year, model);

        @SuppressWarnings("unchecked")
        List<DashboardController.BudgetUsageRow> rows =
                (List<DashboardController.BudgetUsageRow>) model.getAttribute("budgetRows");
        assertEquals(1, rows.size());
        DashboardController.BudgetUsageRow row = rows.get(0);
        assertTrue(row.isBudgetEntered());
        assertEquals(4000L, row.getUsedAmount());
        assertEquals(10000L, row.getAllocatedAmount());
        assertEquals(6000L, row.getRemainingAmount());
        assertEquals(40.0, row.getUsageRate(), 0.001, "使用率=4000/10000*100=40.0のはず");
    }
}
