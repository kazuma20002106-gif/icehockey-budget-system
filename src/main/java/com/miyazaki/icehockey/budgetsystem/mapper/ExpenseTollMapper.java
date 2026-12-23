package com.miyazaki.icehockey.budgetsystem.mapper;

import com.miyazaki.icehockey.budgetsystem.model.ExpenseToll;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;

@Mapper
public interface ExpenseTollMapper {
    int insert(ExpenseToll toll);
    List<ExpenseToll> findByExpenseId(@Param("expenseId") int expenseId);
}
