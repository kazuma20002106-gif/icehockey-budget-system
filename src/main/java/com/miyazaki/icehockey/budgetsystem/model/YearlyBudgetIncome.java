package com.miyazaki.icehockey.budgetsystem.model;

import java.time.LocalDateTime;

public class YearlyBudgetIncome {
    private Integer id;
    private Integer fiscalYear;
    private Integer budgetTypeId;
    private Long burdenCharge;
    private Long otherIncome;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Integer getFiscalYear() { return fiscalYear; }
    public void setFiscalYear(Integer fiscalYear) { this.fiscalYear = fiscalYear; }

    public Integer getBudgetTypeId() { return budgetTypeId; }
    public void setBudgetTypeId(Integer budgetTypeId) { this.budgetTypeId = budgetTypeId; }

    public Long getBurdenCharge() { return burdenCharge; }
    public void setBurdenCharge(Long burdenCharge) { this.burdenCharge = burdenCharge; }

    public Long getOtherIncome() { return otherIncome; }
    public void setOtherIncome(Long otherIncome) { this.otherIncome = otherIncome; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
