package com.miyazaki.icehockey.budgetsystem.controller;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.BudgetTypeMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.ProjectMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.BudgetType;
import com.miyazaki.icehockey.budgetsystem.model.Project;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import com.miyazaki.icehockey.budgetsystem.service.BudgetSaveService;
import com.miyazaki.icehockey.budgetsystem.service.UserSettingService;
import com.miyazaki.icehockey.budgetsystem.service.YearlyBudgetIncomeService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cycle 34 F-2: 予算管理の統合保存経路(/budget-allocations/save)が、
 * 「空欄は既存値を変更しない・0明示だけ更新・不正値は全件不保存」を守ることを
 * DB接続なし(MockitoでMapper/Service差し替え)で検証する。
 * 実DB書込みが起きないことは、BudgetSaveServiceへ渡される更新リストの中身をキャプチャして確認する。
 */
@WebMvcTest(BudgetAllocationController.class)
class BudgetAllocationControllerSaveTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private BudgetAllocationMapper budgetAllocationMapper;
    @MockitoBean private ProjectMapper projectMapper;
    @MockitoBean private BudgetTypeMapper budgetTypeMapper;
    @MockitoBean private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;
    @MockitoBean private YearlyBudgetIncomeService yearlyBudgetIncomeService;
    @MockitoBean private BudgetSaveService budgetSaveService;
    @MockitoBean private UserSettingService userSettingService;

    private void stubValidTypesAndKeys(int year, String... categories) {
        BudgetType t1 = new BudgetType();
        t1.setId(1);
        t1.setName("選手強化費");
        when(budgetTypeMapper.findAll()).thenReturn(List.of(t1));

        List<Project> projects = new java.util.ArrayList<>();
        for (String cat : categories) {
            Project p = new Project();
            p.setBudgetTypeId(1);
            p.setTargetCategory(cat);
            projects.add(p);
        }
        when(projectMapper.findFiltered(year, null, null, null, null, null)).thenReturn(projects);
    }

    @SuppressWarnings("unchecked")
    private List<BudgetAllocation> captureAllocationUpdates() {
        ArgumentCaptor<List<BudgetAllocation>> captor = ArgumentCaptor.forClass(List.class);
        verify(budgetSaveService).saveAll(captor.capture(), any());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private List<YearlyBudgetIncome> captureIncomeUpdates() {
        ArgumentCaptor<List<YearlyBudgetIncome>> captor = ArgumentCaptor.forClass(List.class);
        verify(budgetSaveService).saveAll(any(), captor.capture());
        return captor.getValue();
    }

    // ===== ケース1: 未登録の全欄空欄 → allocation/incomeとも新規行0件 =====
    @Test
    void allBlank_unregistered_producesZeroUpdates() throws Exception {
        int year = 2026;
        stubValidTypesAndKeys(year, "成年男子");
        when(yearlyBudgetIncomeMapper.findByFiscalYear(year)).thenReturn(List.of());

        mockMvc.perform(post("/budget-allocations/save")
                        .param("year", String.valueOf(year))
                        .param("budgetTypeIds", "1")
                        .param("targetCategories", "成年男子")
                        .param("allocatedAmounts", "")
                        .param("incomeBudgetTypeIds", "1")
                        .param("burdenCharges", "")
                        .param("otherIncomes", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/budget-allocations?year=" + year + "&saved=1"));

        assertTrue(captureAllocationUpdates().isEmpty(), "空欄のみの内示額はupsertへ渡さない");
        assertTrue(captureIncomeUpdates().isEmpty(), "空欄のみの負担金・その他収入はupsertへ渡さない");
    }

    // ===== ケース2: 既存値がある状態で全欄空欄送信 → 更新リストは空のまま（既存値へ触れない） =====
    @Test
    void allBlank_withExistingValues_stillProducesZeroUpdates() throws Exception {
        int year = 2026;
        stubValidTypesAndKeys(year, "成年男子");

        YearlyBudgetIncome existing = new YearlyBudgetIncome();
        existing.setBudgetTypeId(1);
        existing.setBurdenCharge(3000L);
        existing.setOtherIncome(500L);
        when(yearlyBudgetIncomeMapper.findByFiscalYear(year)).thenReturn(List.of(existing));

        mockMvc.perform(post("/budget-allocations/save")
                        .param("year", String.valueOf(year))
                        .param("budgetTypeIds", "1")
                        .param("targetCategories", "成年男子")
                        .param("allocatedAmounts", "")
                        .param("incomeBudgetTypeIds", "1")
                        .param("burdenCharges", "")
                        .param("otherIncomes", ""))
                .andExpect(status().is3xxRedirection());

        assertTrue(captureAllocationUpdates().isEmpty(), "既存の内示額は空欄送信では更新リストに入らない＝不変");
        assertTrue(captureIncomeUpdates().isEmpty(), "既存の負担金・その他収入は空欄送信では更新リストに入らない＝不変");
    }

    // ===== ケース3: 0の明示入力 → allocation/incomeとも0として更新リストへ入る =====
    @Test
    void explicitZero_isIncludedAsZero() throws Exception {
        int year = 2026;
        stubValidTypesAndKeys(year, "成年男子");
        when(yearlyBudgetIncomeMapper.findByFiscalYear(year)).thenReturn(List.of());

        mockMvc.perform(post("/budget-allocations/save")
                        .param("year", String.valueOf(year))
                        .param("budgetTypeIds", "1")
                        .param("targetCategories", "成年男子")
                        .param("allocatedAmounts", "0")
                        .param("incomeBudgetTypeIds", "1")
                        .param("burdenCharges", "0")
                        .param("otherIncomes", "0"))
                .andExpect(status().is3xxRedirection());

        List<BudgetAllocation> allocUpdates = captureAllocationUpdates();
        assertEquals(1, allocUpdates.size());
        assertEquals(0L, allocUpdates.get(0).getAllocatedAmount());

        List<YearlyBudgetIncome> incomeUpdates = captureIncomeUpdates();
        assertEquals(1, incomeUpdates.size());
        assertEquals(0L, incomeUpdates.get(0).getBurdenCharge());
        assertEquals(0L, incomeUpdates.get(0).getOtherIncome());
    }

    // ===== ケース4: 一部だけ数値を入力 → その値だけ更新され、他の既存値は不変（列単位マージを含む） =====
    @Test
    void partialInput_onlyFilledFieldsUpdated_othersPreserved() throws Exception {
        int year = 2026;
        stubValidTypesAndKeys(year, "成年男子", "成年女子");

        YearlyBudgetIncome existing = new YearlyBudgetIncome();
        existing.setBudgetTypeId(1);
        existing.setBurdenCharge(1111L);
        existing.setOtherIncome(2222L);
        when(yearlyBudgetIncomeMapper.findByFiscalYear(year)).thenReturn(List.of(existing));

        mockMvc.perform(post("/budget-allocations/save")
                        .param("year", String.valueOf(year))
                        .param("budgetTypeIds", "1", "1")
                        .param("targetCategories", "成年男子", "成年女子")
                        .param("allocatedAmounts", "5000", "")
                        .param("incomeBudgetTypeIds", "1")
                        .param("burdenCharges", "9999")
                        .param("otherIncomes", ""))
                .andExpect(status().is3xxRedirection());

        List<BudgetAllocation> allocUpdates = captureAllocationUpdates();
        assertEquals(1, allocUpdates.size(), "空欄の成年女子行は更新リストに入らない");
        assertEquals("成年男子", allocUpdates.get(0).getTargetCategory());
        assertEquals(5000L, allocUpdates.get(0).getAllocatedAmount());

        List<YearlyBudgetIncome> incomeUpdates = captureIncomeUpdates();
        assertEquals(1, incomeUpdates.size());
        assertEquals(9999L, incomeUpdates.get(0).getBurdenCharge(), "入力された負担金だけ更新される");
        assertEquals(2222L, incomeUpdates.get(0).getOtherIncome(), "空欄のその他収入は既存値をそのまま引き継ぐ（列単位マージ）");
    }

    // ===== 追加ケース: 内示額の対象行が0件の年度でも、負担金・その他収入だけの保存を妨げない =====
    // CCクルーA指摘: rows(内示額テーブル)が空だとhidden入力自体が送信されずbudgetTypeIds等が
    // まるごとnullになる。これを「不正入力」と誤判定して負担金・その他収入まで保存拒否しないことを確認する。
    @Test
    void noAllocationRows_incomeOnlySaveStillSucceeds() throws Exception {
        int year = 2026;
        // stubValidTypesAndKeysを使わず、活動が1件もない年度（内示額テーブル非表示）を再現する
        when(projectMapper.findFiltered(year, null, null, null, null, null)).thenReturn(List.of());
        BudgetType t1 = new BudgetType();
        t1.setId(1);
        t1.setName("選手強化費");
        when(budgetTypeMapper.findAll()).thenReturn(List.of(t1));
        when(yearlyBudgetIncomeMapper.findByFiscalYear(year)).thenReturn(List.of());

        mockMvc.perform(post("/budget-allocations/save")
                        .param("year", String.valueOf(year))
                        .param("incomeBudgetTypeIds", "1")
                        .param("burdenCharges", "3000")
                        .param("otherIncomes", "500"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/budget-allocations?year=" + year + "&saved=1"));

        assertTrue(captureAllocationUpdates().isEmpty(), "内示額テーブルが空なので更新リストも空のまま");
        List<YearlyBudgetIncome> incomeUpdates = captureIncomeUpdates();
        assertEquals(1, incomeUpdates.size());
        assertEquals(3000L, incomeUpdates.get(0).getBurdenCharge());
        assertEquals(500L, incomeUpdates.get(0).getOtherIncome());
    }

    // ===== ケース5: 一項目だけ負数・小数・文字 → 両表とも更新リストへ渡らない（saveAll自体を呼ばない） =====
    @Test
    void invalidAmount_negative_abortsBeforeAnyWrite() throws Exception {
        int year = 2026;
        stubValidTypesAndKeys(year, "成年男子");
        when(yearlyBudgetIncomeMapper.findByFiscalYear(year)).thenReturn(List.of());

        mockMvc.perform(post("/budget-allocations/save")
                        .param("year", String.valueOf(year))
                        .param("budgetTypeIds", "1")
                        .param("targetCategories", "成年男子")
                        .param("allocatedAmounts", "-500")
                        .param("incomeBudgetTypeIds", "1")
                        .param("burdenCharges", "")
                        .param("otherIncomes", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/budget-allocations?year=" + year + "&error=invalid_amount"));

        verify(budgetSaveService, never()).saveAll(any(), any());
    }

    @Test
    void invalidAmount_nonNumericIncome_abortsBeforeAnyWrite() throws Exception {
        int year = 2026;
        stubValidTypesAndKeys(year, "成年男子");
        when(yearlyBudgetIncomeMapper.findByFiscalYear(year)).thenReturn(List.of());

        mockMvc.perform(post("/budget-allocations/save")
                        .param("year", String.valueOf(year))
                        .param("budgetTypeIds", "1")
                        .param("targetCategories", "成年男子")
                        .param("allocatedAmounts", "1000")
                        .param("incomeBudgetTypeIds", "1")
                        .param("burdenCharges", "abc")
                        .param("otherIncomes", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/budget-allocations?year=" + year + "&error=invalid_amount"));

        verify(budgetSaveService, never()).saveAll(any(), any());
    }
}
