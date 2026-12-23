package com.miyazaki.icehockey.budgetsystem.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class Expense {
    /** 更新だけでは変更しない。初回マイグレーション・旧データの既定値（高速代混入未確認）。 */
    public static final String TOLL_STATUS_LEGACY_UNCONFIRMED = "LEGACY_UNCONFIRMED";
    /** 新規登録、または利用者が確認して保存したデータ。 */
    public static final String TOLL_STATUS_CONFIRMED = "CONFIRMED";

    private Integer id;
    private Integer projectParticipantId;

    private LocalDate expenseDate; // 期日
    private String transportMethod; // 航空機・バス or 電車・車
    private String transportRoute; // 区間
    private Integer transportDistanceKm; // 距離

    private Integer transportCost;
    private Integer accommodationCost;
    private Integer miscellaneousCost;

    private LocalDate receiptDate; // 受領日

    // Cycle 46: 有料道路代（高速代）
    private String tollStatus = TOLL_STATUS_CONFIRMED; // DBのDEFAULT('LEGACY_UNCONFIRMED')は既存行専用。新規Javaインスタンスの既定はCONFIRMED。
    private LocalDateTime tollConfirmedAt;
    private List<ExpenseToll> tolls = new ArrayList<>();
    // フォーム送信専用（DB非保存）。利用者がこの行の「元の交通費に有料道路代が含まれていないことを
    // 確認しました」チェックを入れて保存したときだけtrueが届く。クライアント申告だけで確定扱いにはせず、
    // ProjectService側でDBの現在値と突き合わせてから toll_status の遷移可否を判定する（Dex P2 1-4）。
    private boolean tollConfirmed;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public Integer getProjectParticipantId() { return projectParticipantId; }
    public void setProjectParticipantId(Integer projectParticipantId) { this.projectParticipantId = projectParticipantId; }

    public LocalDate getExpenseDate() { return expenseDate; }
    public void setExpenseDate(LocalDate expenseDate) { this.expenseDate = expenseDate; }

    public String getTransportMethod() { return transportMethod; }
    public void setTransportMethod(String transportMethod) { this.transportMethod = transportMethod; }

    public String getTransportRoute() { return transportRoute; }
    public void setTransportRoute(String transportRoute) { this.transportRoute = transportRoute; }

    public Integer getTransportDistanceKm() { return transportDistanceKm; }
    public void setTransportDistanceKm(Integer transportDistanceKm) { this.transportDistanceKm = transportDistanceKm; }

    public Integer getTransportCost() { return transportCost; }
    public void setTransportCost(Integer transportCost) { this.transportCost = transportCost; }

    public Integer getAccommodationCost() { return accommodationCost; }
    public void setAccommodationCost(Integer accommodationCost) { this.accommodationCost = accommodationCost; }

    public Integer getMiscellaneousCost() { return miscellaneousCost; }
    public void setMiscellaneousCost(Integer miscellaneousCost) { this.miscellaneousCost = miscellaneousCost; }

    public LocalDate getReceiptDate() { return receiptDate; }
    public void setReceiptDate(LocalDate receiptDate) { this.receiptDate = receiptDate; }

    public String getTollStatus() { return tollStatus; }
    public void setTollStatus(String tollStatus) { this.tollStatus = tollStatus; }

    public LocalDateTime getTollConfirmedAt() { return tollConfirmedAt; }
    public void setTollConfirmedAt(LocalDateTime tollConfirmedAt) { this.tollConfirmedAt = tollConfirmedAt; }

    public List<ExpenseToll> getTolls() { return tolls; }
    public void setTolls(List<ExpenseToll> tolls) { this.tolls = (tolls != null) ? tolls : new ArrayList<>(); }

    public boolean isTollConfirmed() { return tollConfirmed; }
    public void setTollConfirmed(boolean tollConfirmed) { this.tollConfirmed = tollConfirmed; }

    /** 有料道路代の合計（long）。様式2-4・2-2-1・2-2・2-3・画面集計で燃料代へ1回だけ加算する。 */
    public long getTollTotal() {
        long sum = 0L;
        for (ExpenseToll t : tolls) {
            if (t.getAmount() != null) sum += t.getAmount();
        }
        return sum;
    }

    /**
     * 高速代混入の可能性があり未確認のまま（Dex P2 3.3）。自家用車かつ交通費1円以上かつ
     * toll_status==LEGACY_UNCONFIRMEDのときだけtrue。自動推定（距離×単価一致など）は行わない。
     */
    public boolean isLegacyUnconfirmedToll() {
        return TOLL_STATUS_LEGACY_UNCONFIRMED.equals(tollStatus)
                && "自家用車".equals(transportMethod)
                && transportCost != null && transportCost > 0;
    }

    /**
     * 1参加者に複数Expenseがある場合の表示用集約。
     * 数値項目（交通費・宿泊費・雑費・有料道路代）は全件合算し（Dex P2 1-6: long集計）、
     * 非数値項目（期日・交通手段・区間・距離・受領日）は先頭1件を踏襲する。
     * toll_statusは、1件でもLEGACY_UNCONFIRMEDがあれば集約後もLEGACY_UNCONFIRMEDとし、
     * 未確認の混在を隠さない（Dex P2 1-6指摘対応）。
     * exListが空またはnullならnullを返す。
     */
    public static Expense aggregate(List<Expense> exList) {
        if (exList == null || exList.isEmpty()) return null;
        Expense first = exList.get(0);
        Expense agg = new Expense();
        agg.setExpenseDate(first.getExpenseDate());
        agg.setTransportMethod(first.getTransportMethod());
        agg.setTransportRoute(first.getTransportRoute());
        agg.setTransportDistanceKm(first.getTransportDistanceKm());
        agg.setReceiptDate(first.getReceiptDate());

        long transport = 0L, accommodation = 0L, misc = 0L;
        List<ExpenseToll> allTolls = new ArrayList<>();
        String aggStatus = TOLL_STATUS_CONFIRMED;
        for (Expense e : exList) {
            if (e.getTransportCost() != null) transport += e.getTransportCost();
            if (e.getAccommodationCost() != null) accommodation += e.getAccommodationCost();
            if (e.getMiscellaneousCost() != null) misc += e.getMiscellaneousCost();
            allTolls.addAll(e.getTolls());
            if (e.isLegacyUnconfirmedToll()) aggStatus = TOLL_STATUS_LEGACY_UNCONFIRMED;
        }
        // 表示用集約のみで、Excel出力の金額計算は(int)キャストせずlongのまま各呼出元で扱う前提のため、
        // ここでは既存のInteger型フィールドへ収める互換性を優先する（合計が1人分の範囲でInteger桁を
        // 超えることは実運用上想定しない。将来の安全のためlong集計はExcelExportService側でも共有する）。
        agg.setTransportCost((int) transport);
        agg.setAccommodationCost((int) accommodation);
        agg.setMiscellaneousCost((int) misc);
        agg.setTolls(allTolls);
        agg.setTollStatus(aggStatus);
        return agg;
    }
}
