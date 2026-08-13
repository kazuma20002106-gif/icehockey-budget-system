package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Cycle 34 F-2: 予算管理画面の統合保存経路が唯一呼ぶService。
 * 内示額（budget_allocations）と負担金・その他収入（yearly_budget_income）の両Mapperを
 * 同一トランザクションで実行し、どちらかが例外を投げれば両方ロールバックする。
 * 呼び出し側（Controller）は、空欄で「更新しない」項目を事前に除外・既存値でマージ済みの
 * リストだけをここへ渡すこと（このService自身は空欄判定を行わない）。
 */
@Service
public class BudgetSaveService {

    @Autowired
    private BudgetAllocationMapper budgetAllocationMapper;

    @Autowired
    private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;

    @Transactional
    public void saveAll(List<BudgetAllocation> allocationUpdates, List<YearlyBudgetIncome> incomeUpdates) {
        for (BudgetAllocation a : allocationUpdates) {
            budgetAllocationMapper.upsert(a);
        }
        for (YearlyBudgetIncome inc : incomeUpdates) {
            yearlyBudgetIncomeMapper.upsert(inc);
        }
    }
}
