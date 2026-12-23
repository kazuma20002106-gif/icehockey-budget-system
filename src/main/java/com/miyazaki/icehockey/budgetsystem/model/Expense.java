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

    /** 有料道路代の概念がなく構造的に混入し得ない、既知の公共交通手段（Dex P4 NG-17）。 */
    private static final java.util.Set<String> KNOWN_NO_TOLL_PUBLIC_TRANSPORT_METHODS =
            java.util.Set.of("航空機", "バス", "電車");

    /**
     * 高速代混入の可能性があり未確認のまま（Dex P2 3.3、P4 NG-1/NG-3/NG-17）。
     * toll_statusがCONFIRMED以外（LEGACY_UNCONFIRMED・null・想定外の値を含む）で、かつ
     * transportMethodが既知の公共交通手段（航空機・バス・電車、有料道路代の概念がなく構造的に
     * 混入し得ない）のいずれでもない場合はすべてtrue。
     * 0円・NULLの交通費も「有料道路代未使用」と推定せず対象に含める（P4 NG-1/NG-3: 0/NULLを
     * 安全側＝未確認として扱う）。自動推定（距離×単価一致など）は行わない。
     * 以前は「transportMethod=='自家用車'のときだけ」判定していたが、これはtransportMethodが
     * null・空文字・想定外の値（未知の交通手段、データ不整合）の場合を暗黙に「公共交通＝対象外」
     * 扱いしてしまい、実際は自家用車だが手段が壊れている／未入力のデータの混入可能性を見逃す
     * （P4 Take3 NG-17）。既知の公共交通手段だけを明示的に除外し、それ以外（自家用車・null・
     * 空文字・未知の値）はすべて未確認判定の対象に含める、安全側のホワイトリスト方式に変更した。
     */
    public boolean isLegacyUnconfirmedToll() {
        if (transportMethod != null && KNOWN_NO_TOLL_PUBLIC_TRANSPORT_METHODS.contains(transportMethod)) return false;
        return !TOLL_STATUS_CONFIRMED.equals(tollStatus);
    }

    /**
     * 集約後（aggregate()の戻り値）の状態を見るための判定（Dex P4 NG-3）。aggregate()は各要素を
     * 個別にisLegacyUnconfirmedToll()で判定した結果をtollStatusへ確定済みのため、集約後のオブジェクト
     * （transportMethodは先頭要素由来で集約全体を代表しない）に対してisLegacyUnconfirmedToll()を
     * 再度呼ぶと、先頭要素が公共交通・後続要素が未確認自家用車の場合に判定漏れが起こる。
     * 呼び出し元（Excel出力のpreflight等）はこちらを使い、tollStatusの値だけで判定する。
     */
    public boolean hasUnconfirmedTollStatus() {
        return !TOLL_STATUS_CONFIRMED.equals(tollStatus);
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
        // PROJECT_RULES.md 2章・Dex(P4) NG-10是正: long集計のままInteger範囲を超えるかどうかだけを
        // 判定し、超える場合は(int)キャストで無断丸め（Integer.MAX_VALUEへの飽和を含む）せず、
        // 呼び出し元を直ちに停止させる。aggregate()は一覧・プレビュー・ダッシュボード・Excel出力の
        // いずれからも、まだ何もHTTPレスポンスへ書き出していない段階（画面描画・ワークブック生成前）
        // で呼ばれるため、ここで止めれば誤った金額が利用者に渡ることはない。
        requireWithinIntRange(transport, "交通費");
        requireWithinIntRange(accommodation, "宿泊費");
        requireWithinIntRange(misc, "個人雑費");
        agg.setTransportCost((int) transport);
        agg.setAccommodationCost((int) accommodation);
        agg.setMiscellaneousCost((int) misc);
        agg.setTolls(allTolls);
        agg.setTollStatus(aggStatus);
        return agg;
    }

    private static void requireWithinIntRange(long v, String label) {
        if (v > Integer.MAX_VALUE || v < Integer.MIN_VALUE) {
            throw new ExpenseAmountOverflowException(
                    label + "の合計(" + v + ")がInteger範囲を超えています。金額を無断で丸めずに停止します。");
        }
    }
}
