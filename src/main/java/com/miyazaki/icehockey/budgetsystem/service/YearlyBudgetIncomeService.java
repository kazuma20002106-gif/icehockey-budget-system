package com.miyazaki.icehockey.budgetsystem.service;

import com.miyazaki.icehockey.budgetsystem.mapper.YearlyBudgetIncomeMapper;
import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Cycle 28 Take3: 負担金・その他収入（年度×補助金区分単位）の保存。
 * 3区分（選手強化費/トップチーム/ふるさと）の保存を1トランザクションにまとめ、
 * 途中で1件でも失敗すれば全区分をロールバックする（Excel側へ部分的な数字が反映されるのを防ぐ）。
 */
@Service
public class YearlyBudgetIncomeService {

    @Autowired
    private YearlyBudgetIncomeMapper yearlyBudgetIncomeMapper;

    @Transactional
    public void saveAll(List<YearlyBudgetIncome> rows) {
        for (YearlyBudgetIncome row : rows) {
            yearlyBudgetIncomeMapper.upsert(row);
        }
    }
}
