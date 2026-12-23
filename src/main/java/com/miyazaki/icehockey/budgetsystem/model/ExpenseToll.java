package com.miyazaki.icehockey.budgetsystem.model;

/**
 * Cycle 46: 有料道路代（高速代）の明細1件（往路・復路・その他）。
 * expenses 1件（参加者1人の1活動分の経費）に0件以上紐づく。様式2-6には含めず、
 * 様式2-4・2-2-1・2-2・2-3・画面集計にのみ Expense.getTollTotal() 経由で1回だけ合算する。
 */
public class ExpenseToll {
    private Integer id;
    private Integer expenseId;
    private Integer sortOrder; // 1=往路, 2=復路, 3以降=追加区間
    private String directionLabel; // '往路' / '復路' / 'その他'
    private String routeLabel; // 利用区間（例: 宮崎IC～えびのIC）
    private Integer amount; // 金額（円、0以上の整数）

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Integer getExpenseId() { return expenseId; }
    public void setExpenseId(Integer expenseId) { this.expenseId = expenseId; }

    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }

    public String getDirectionLabel() { return directionLabel; }
    public void setDirectionLabel(String directionLabel) { this.directionLabel = directionLabel; }

    public String getRouteLabel() { return routeLabel; }
    public void setRouteLabel(String routeLabel) { this.routeLabel = routeLabel; }

    public Integer getAmount() { return amount; }
    public void setAmount(Integer amount) { this.amount = amount; }
}
