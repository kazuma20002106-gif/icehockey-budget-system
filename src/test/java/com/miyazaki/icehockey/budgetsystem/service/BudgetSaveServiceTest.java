package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.BudgetAllocationMapper;
import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.BudgetAllocation;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Cycle 34 F-2 P2 2.3-6: 予算一括保存(BudgetSaveService)が、内示額(budget_allocations)と
 * 負担金・その他収入(yearly_budget_income)を単一トランザクションで扱い、片方のMapperが
 * 例外を投げた場合に、先行して実DBへ書き込まれていたもう片方も含めて全件ロールバックされることを
 * 実DB(テスト専用年度)で検証する。YearlyBudgetIncomeServiceTestと同じPROPAGATION_REQUIRES_NEWパターンで
 * 実際のROLLBACKを観測する。
 */
@SpringBootTest
@Transactional
class BudgetSaveServiceTest {

    @Autowired private BudgetSaveService budgetSaveService;
    @Autowired private BudgetAllocationMapper budgetAllocationMapper;
    @Autowired private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    private void runInNewTransactionExpectingRollback(Runnable action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.execute(status -> {
            action.run();
            return null;
        });
    }

    private <T> T runInNewTransaction(java.util.function.Supplier<T> action) {
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    @Test
    void saveAll_bothValid_savesBothTablesInOneCall() {
        int year = 9003; // 実データと衝突しない仮の年度番号
        BudgetAllocation alloc = allocation(year, 1, "成年男子", 12345L);
        YearlyBudgetIncome inc = income(year, 1, 1000L, 200L);

        budgetSaveService.saveAll(List.of(alloc), List.of(inc));

        assertEquals(1, budgetAllocationMapper.findByFiscalYear(year).size());
        assertEquals(1, yearlyBudgetIncomeMapper.findByFiscalYear(year).size());
    }

    /**
     * budget_allocations側は実在するbudget_type_id=1で先に正常に書き込まれた後、
     * yearly_budget_income側を存在しないbudget_type_id(999)にしてFK違反を起こす。
     * これにより「最初から書かれていないだけ」ではなく「書かれた後に本当にロールバックされた」ことを証明する。
     */
    @Test
    void saveAll_incomeFailsAfterAllocationAlreadyWritten_rollsBackBothTables() {
        int year = 9003;
        BudgetAllocation alloc = allocation(year, 1, "成年男子", 99999L);
        YearlyBudgetIncome badIncome = income(year, 999, 1000L, 0L); // 存在しないbudget_type_id -> FK違反

        assertThrows(DataIntegrityViolationException.class, () ->
                runInNewTransactionExpectingRollback(() ->
                        budgetSaveService.saveAll(List.of(alloc), List.of(badIncome))));

        long allocCount = runInNewTransaction(() -> (long) budgetAllocationMapper.findByFiscalYear(year).size());
        long incomeCount = runInNewTransaction(() -> (long) yearlyBudgetIncomeMapper.findByFiscalYear(year).size());
        assertEquals(0, allocCount,
                "yearly_budget_income側がFK違反で失敗した場合、先に書き込まれていたbudget_allocations側も" +
                        "同一トランザクションでロールバックされ、1件も残らないはず");
        assertEquals(0, incomeCount);
    }

    private BudgetAllocation allocation(int year, int budgetTypeId, String category, long amount) {
        BudgetAllocation a = new BudgetAllocation();
        a.setFiscalYear(year);
        a.setBudgetTypeId(budgetTypeId);
        a.setTargetCategory(category);
        a.setAllocatedAmount(amount);
        return a;
    }

    private YearlyBudgetIncome income(int year, int budgetTypeId, Long burden, Long other) {
        YearlyBudgetIncome i = new YearlyBudgetIncome();
        i.setFiscalYear(year);
        i.setBudgetTypeId(budgetTypeId);
        i.setBurdenCharge(burden);
        i.setOtherIncome(other);
        return i;
    }
}
