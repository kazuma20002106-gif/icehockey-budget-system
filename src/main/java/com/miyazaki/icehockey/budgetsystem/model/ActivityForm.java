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
    /**
     * Dex(P4) NG-14: この保存で利用者が画面上で明示的に削除した既存参加者ID（id>0）のカンマ区切り
     * 一覧（hidden input由来、removeRow()が追記する）。baselineParticipantIdsとの差分だけでは
     * 「明示削除」と「送信の不正な欠落」を区別できないため、現在のDB行集合＝送信された既存行＋
     * このリストのIDという等式を保存時に検証する基準として使う。
     */
    private String deletedParticipantIds = "";
    /**
     * Dex(P4) Take5 NG-22是正: この保存で利用者が画面上で明示的に削除した有料道路代明細ID（id>0）の
     * カンマ区切り一覧（hidden input由来、removeTollRow()が追記する）。経費ID一致検査（NG-18）だけでは
     * 「経費IDが同じなら子tollsは全置換してよい」という誤った前提で、送信から単に欠落した既存toll行
     * （利用者の明示操作ではない、送信漏れ・JSバグ等）も「削除された」と区別なく扱ってしまい、
     * 画面値・DB・印刷結果が確認なしに減り得た（Take5 P4 NG-22）。各既存expenseの現在のtoll ID集合＝
     * 「送信された既存toll行」∪「このリストのID」と一致することを保存時に要求する。
     */
    private String deletedTollIds = "";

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

    public String getDeletedParticipantIds() { return deletedParticipantIds; }
    public void setDeletedParticipantIds(String deletedParticipantIds) { this.deletedParticipantIds = deletedParticipantIds; }

    public String getDeletedTollIds() { return deletedTollIds; }
    public void setDeletedTollIds(String deletedTollIds) { this.deletedTollIds = deletedTollIds; }
}
