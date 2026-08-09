package com.miyazaki.icehockey.budgetsystem.mapper;

import com.miyazaki.icehockey.budgetsystem.model.YearlyBudgetIncome;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface YearlyBudgetIncomeMapper {
    List<YearlyBudgetIncome> findByFiscalYear(@Param("fiscalYear") int fiscalYear);
    void upsert(YearlyBudgetIncome income);
}
