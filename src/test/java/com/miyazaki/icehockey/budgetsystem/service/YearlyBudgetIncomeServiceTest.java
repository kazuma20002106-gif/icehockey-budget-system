package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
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

    /**
     * P4差し戻し(Take2) NG-1対応: Mockito/ReflectionTestUtilsによるmapper差し替えをやめ、
     * 実mapper・実DBに対して3件目だけを存在しないbudget_type_id(999)にして外部キー違反を起こす。
     * budgetTypeId=1・2は実際にDBへ書き込まれた後で3件目が失敗するため、
     * 「最初から書かれていないだけ」ではなく「書かれた後に本当にロールバックされた」ことを証明できる。
     */
    @Test
    void saveAll_thirdRowFails_rollsBackFirstTwoRowsToo() {
        int year = 9002;
        YearlyBudgetIncome t1 = income(year, 1, 1000L, 0L);
        YearlyBudgetIncome t2 = income(year, 2, 2000L, 0L);
        YearlyBudgetIncome t3 = income(year, 999, 3000L, 0L); // 存在しないbudget_type_id -> FK違反

        assertThrows(DataIntegrityViolationException.class, () ->
                runInNewTransactionExpectingRollback(() ->
                        yearlyBudgetIncomeService.saveAll(Arrays.asList(t1, t2, t3))));

        long count = runInNewTransaction(() -> (long) yearlyBudgetIncomeMapper.findByFiscalYear(year).size());
        assertEquals(0, count,
                "budgetTypeId=999(存在しない区分)の保存が失敗した場合、先に実際にDBへ書き込まれていた" +
                        "budgetTypeId=1・2の行も含めて全件ロールバックされ、1件も残らないはず");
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
