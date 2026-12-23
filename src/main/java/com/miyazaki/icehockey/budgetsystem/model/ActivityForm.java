package com.miyazaki.icehockey.budgetsystem.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 活動日入力（新規・編集）の1ページ統合フォーム。
 * 基本情報(Project)・施設その他経費(Summary)・参加者名簿(2-5)・個人別支出(2-6)をまとめて受け取る。
 */
public class ActivityForm {
    private Project project = new Project();
    private ProjectSummaryExpense summary = new ProjectSummaryExpense();
    private List<ProjectParticipant> participants = new ArrayList<>();
    private List<Expense> expenses = new ArrayList<>();
    /** 自家用車ガソリン単価（円/km）。次回以降の新規入力の既定値として保存する（Cycle 38）。保存済み交通費の再計算には使わない。 */
    private Integer transportRate;
    /**
     * Dex(P4) NG-11: フォームを開いた時点でDBに存在した参加者IDのカンマ区切り一覧（hidden input由来）。
     * 画面の行削除(removeRow)の影響を受けない別経路の値で、保存時に「明示削除」と「不正な欠落
     * （他操作による競合・送信の欠落）」を区別するために使う。新規活動フォームでは空文字のまま届く。
     */
    private String baselineParticipantIds = "";

    public Project getProject() { return project; }
    public void setProject(Project project) { this.project = project; }

    public ProjectSummaryExpense getSummary() { return summary; }
    public void setSummary(ProjectSummaryExpense summary) { this.summary = summary; }

    public List<ProjectParticipant> getParticipants() { return participants; }
    public void setParticipants(List<ProjectParticipant> participants) { this.participants = participants; }

    public List<Expense> getExpenses() { return expenses; }
    public void setExpenses(List<Expense> expenses) { this.expenses = expenses; }

    public Integer getTransportRate() { return transportRate; }
    public void setTransportRate(Integer transportRate) { this.transportRate = transportRate; }

    public String getBaselineParticipantIds() { return baselineParticipantIds; }
    public void setBaselineParticipantIds(String baselineParticipantIds) { this.baselineParticipantIds = baselineParticipantIds; }
}
