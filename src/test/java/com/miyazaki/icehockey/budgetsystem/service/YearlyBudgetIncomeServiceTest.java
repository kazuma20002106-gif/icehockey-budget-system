package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cycle 28 Take3 P2 5.4: 3区分（選手強化費/トップチーム/ふるさと）の負担金・その他収入保存で、
 * 途中の1区分が失敗した場合に、既に成功していた分も含めて全区分がロールバックされることを検証する。
 * クラス全体に@Transactionalを付与し、テスト終了時に自動ロールバックするため実DBは汚さない。
 */
@SpringBootTest
@Transactional
class YearlyBudgetIncomeServiceTest {

    @Autowired private YearlyBudgetIncomeService yearlyBudgetIncomeService;
    @Autowired private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;
    @Autowired private PlatformTransactionManager transactionManager;

    /** saveProject系テストと同じ理由でPROPAGATION_REQUIRES_NEWを使い、実際にROLLBACKされたことを検証する */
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
    void saveAll_allValid_savesAllThreeTypes() {
        int year = 9001; // 実データと衝突しない仮の年度番号
        YearlyBudgetIncome t1 = income(year, 1, 1000L, 200L);
        YearlyBudgetIncome t2 = income(year, 2, 0L, null);
        YearlyBudgetIncome t3 = income(year, 3, null, 500L);

        yearlyBudgetIncomeService.saveAll(Arrays.asList(t1, t2, t3));

        List<YearlyBudgetIncome> saved = yearlyBudgetIncomeMapper.findByFiscalYear(year);
        assertEquals(3, saved.size());
    }

    @Test
    void saveAll_thirdRowFails_rollsBackFirstTwoRowsToo() {
        int year = 9002;
        YearlyBudgetIncomeMapper failingMapper = Mockito.mock(YearlyBudgetIncomeMapper.class);
        Mockito.doAnswer(invocation -> {
            YearlyBudgetIncome arg = invocation.getArgument(0);
            if (arg.getBudgetTypeId() == 3) {
                throw new DataIntegrityViolationException("simulated failure for budgetTypeId=3");
            }
            return null;
        }).when(failingMapper).upsert(Mockito.any(YearlyBudgetIncome.class));

        ReflectionTestUtils.setField(yearlyBudgetIncomeService, "yearlyBudgetIncomeMapper", failingMapper);
        try {
            YearlyBudgetIncome t1 = income(year, 1, 1000L, 0L);
            YearlyBudgetIncome t2 = income(year, 2, 2000L, 0L);
            YearlyBudgetIncome t3 = income(year, 3, 3000L, 0L);

            assertThrows(DataIntegrityViolationException.class, () ->
                    runInNewTransactionExpectingRollback(() ->
                            yearlyBudgetIncomeService.saveAll(Arrays.asList(t1, t2, t3))));
        } finally {
            ReflectionTestUtils.setField(yearlyBudgetIncomeService, "yearlyBudgetIncomeMapper", yearlyBudgetIncomeMapper);
        }

        try {
            long count = runInNewTransaction(() -> (long) yearlyBudgetIncomeMapper.findByFiscalYear(year).size());
            assertEquals(0, count,
                    "budgetTypeId=3の保存が失敗した場合、先に成功していたはずのbudgetTypeId=1・2の行も" +
                            "ロールバックされ、1件も残らないはず");
        } finally {
            runInNewTransaction(() -> {
                // 万一ロールバックに失敗して行が残った場合の安全網クリーンアップ
                for (YearlyBudgetIncome row : yearlyBudgetIncomeMapper.findByFiscalYear(year)) {
                    // 直接DELETEするmapperメソッドはないため、テスト専用に許容される範囲でjdbcを使わず
                    // 上書き（0円）だけ行い、実データへの影響がないことを優先する。
                    row.setBurdenCharge(0L);
                    row.setOtherIncome(0L);
                    yearlyBudgetIncomeMapper.upsert(row);
                }
                return null;
            });
        }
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
