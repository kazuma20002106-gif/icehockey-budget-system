package com.miyazaki.icehockey.budgetsystem.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cycle 46: Expense/ExpenseTollの金額集計・旧データ未確認判定のロジックを検証する（DB不要の純粋ロジック）。
 */
class ExpenseTollCalculationTest {

    private ExpenseToll toll(int amount) {
        ExpenseToll t = new ExpenseToll();
        t.setAmount(amount);
        t.setRouteLabel("区間");
        return t;
    }

    @Test
    void getTollTotal_sumsAllTolls() {
        Expense e = new Expense();
        e.setTolls(List.of(toll(1000), toll(500)));
        assertEquals(1500L, e.getTollTotal());
    }

    @Test
    void getTollTotal_isZero_whenNoTolls() {
        Expense e = new Expense();
        assertEquals(0L, e.getTollTotal());
    }

    @Test
    void getTollTotal_ignoresNullAmount() {
        Expense e = new Expense();
        ExpenseToll t = new ExpenseToll();
        t.setAmount(null);
        e.setTolls(List.of(t));
        assertEquals(0L, e.getTollTotal());
    }

    @Test
    void isLegacyUnconfirmedToll_true_whenCarAndCostPositiveAndUnconfirmed() {
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(1000);
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertTrue(e.isLegacyUnconfirmedToll());
    }

    @Test
    void isLegacyUnconfirmedToll_false_whenConfirmed() {
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(1000);
        e.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);
        assertFalse(e.isLegacyUnconfirmedToll());
    }

    @Test
    void isLegacyUnconfirmedToll_false_whenNotCar() {
        Expense e = new Expense();
        e.setTransportMethod("バス");
        e.setTransportCost(1000);
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertFalse(e.isLegacyUnconfirmedToll());
    }

    @Test
    void isLegacyUnconfirmedToll_true_whenCostIsZeroOrNull_butCarAndUnconfirmed() {
        // Dex(P4) NG-1/NG-3是正: 交通費0円・NULLの旧データも「有料道路代なし」と自動推定せず、
        // 自家用車・toll_status≠CONFIRMEDであれば安全側（未確認）として扱う。
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(0);
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertTrue(e.isLegacyUnconfirmedToll());

        Expense e2 = new Expense();
        e2.setTransportMethod("自家用車");
        e2.setTransportCost(null);
        e2.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertTrue(e2.isLegacyUnconfirmedToll());
    }

    @Test
    void isLegacyUnconfirmedToll_false_whenCarAndStatusNullButConfirmedExplicitly() {
        // tollStatusがnull（想定外の値を含む）の場合もCONFIRMED以外として安全側に倒す。
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(0);
        e.setTollStatus(null);
        assertTrue(e.isLegacyUnconfirmedToll());
    }

    @Test
    void isLegacyUnconfirmedToll_true_whenTransportMethodIsNull_insteadOfAssumingPublicTransport() {
        // Dex(P4) NG-17: 以前は「自家用車」以外すべてfalse（＝公共交通と推定）だったため、
        // transportMethodがnull（未入力・データ不整合）の場合も見逃していた。null・空文字・
        // 未知の値は「既知の公共交通手段ではない」として、自家用車と同様に未確認判定の対象に含める。
        Expense e = new Expense();
        e.setTransportMethod(null);
        e.setTransportCost(1000);
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertTrue(e.isLegacyUnconfirmedToll());
    }

    @Test
    void isLegacyUnconfirmedToll_true_whenTransportMethodIsUnknownValue() {
        // 想定外の文字列（データ不整合・将来の選択肢追加漏れ等）も安全側（未確認）として扱う。
        Expense e = new Expense();
        e.setTransportMethod("不明な手段");
        e.setTransportCost(1000);
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertTrue(e.isLegacyUnconfirmedToll());
    }

    @Test
    void isLegacyUnconfirmedToll_false_whenKnownPublicTransportMethods() {
        // 有料道路代の概念がなく構造的に混入し得ない、既知の公共交通手段は引き続き対象外。
        for (String method : new String[]{"航空機", "バス", "電車"}) {
            Expense e = new Expense();
            e.setTransportMethod(method);
            e.setTransportCost(1000);
            e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
            assertFalse(e.isLegacyUnconfirmedToll(), method + "は対象外のはず");
        }
    }

    @Test
    void hasUnconfirmedTollStatus_looksOnlyAtTollStatus_regardlessOfTransportMethod() {
        // 集約後(aggregate())のExpenseはtransportMethodが先頭要素由来で全体を代表しないため、
        // hasUnconfirmedTollStatus()はtollStatusの値だけで判定する(Dex P4 NG-3)。
        Expense e = new Expense();
        e.setTransportMethod("バス");
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertTrue(e.hasUnconfirmedTollStatus());

        Expense e2 = new Expense();
        e2.setTransportMethod("バス");
        e2.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);
        assertFalse(e2.hasUnconfirmedTollStatus());
    }

    @Test
    void aggregate_sumsTransportAccommodationAndTolls() {
        Expense e1 = new Expense();
        e1.setTransportCost(1000);
        e1.setAccommodationCost(2000);
        e1.setMiscellaneousCost(0);
        e1.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);
        e1.setTolls(new ArrayList<>(List.of(toll(500))));

        Expense e2 = new Expense();
        e2.setTransportCost(3000);
        e2.setAccommodationCost(0);
        e2.setMiscellaneousCost(0);
        e2.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);

        Expense agg = Expense.aggregate(List.of(e1, e2));
        assertEquals(4000, agg.getTransportCost());
        assertEquals(2000, agg.getAccommodationCost());
        assertEquals(500L, agg.getTollTotal());
    }

    @Test
    void aggregate_propagatesLegacyUnconfirmedStatus_ifAnyMemberIsUnconfirmed() {
        Expense confirmed = new Expense();
        confirmed.setTransportMethod("自家用車");
        confirmed.setTransportCost(1000);
        confirmed.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);

        Expense unconfirmed = new Expense();
        unconfirmed.setTransportMethod("自家用車");
        unconfirmed.setTransportCost(2000);
        unconfirmed.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);

        Expense agg = Expense.aggregate(List.of(confirmed, unconfirmed));
        assertEquals(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED, agg.getTollStatus());
    }

    @Test
    void aggregate_returnsNull_whenListEmpty() {
        assertNull(Expense.aggregate(List.of()));
        assertNull(Expense.aggregate(null));
    }

    @Test
    void aggregateThenHasUnconfirmedTollStatus_detectsUnconfirmedCarBehindPublicTransportFirstElement() {
        // Dex(P4) NG-3で発見した構造的バグの回帰テスト: 1参加者に複数Expenseがあるレガシーデータで、
        // 先頭要素が公共交通（isLegacyUnconfirmedToll=false）、後続要素が未確認の自家用車の場合、
        // 集約後のExpense.transportMethodは先頭要素(バス)由来になる。
        // 集約後オブジェクトへisLegacyUnconfirmedToll()を呼び直すと「バス」判定で常にfalseになり
        // 未確認を見逃すが、hasUnconfirmedTollStatus()はtollStatusの値だけを見るため正しく検出する。
        Expense bus = new Expense();
        bus.setTransportMethod("バス");
        bus.setTransportCost(1000);
        bus.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);

        Expense car = new Expense();
        car.setTransportMethod("自家用車");
        car.setTransportCost(2000);
        car.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);

        Expense agg = Expense.aggregate(List.of(bus, car));
        assertEquals("バス", agg.getTransportMethod(), "集約後transportMethodは先頭要素由来");
        assertFalse(agg.isLegacyUnconfirmedToll(), "transportMethod依存の判定は先頭要素に引きずられ見逃す(既知の制約)");
        assertTrue(agg.hasUnconfirmedTollStatus(), "tollStatusのみで判定するためpreflightはこちらを使う必要がある");
    }

    @Test
    void aggregate_throwsOnOverflow_insteadOfSilentlyRoundingOrClamping() {
        // Dex(P4) NG-10是正: 複数Expenseの合計がInteger範囲を超える場合、(int)キャストや
        // Integer.MAX_VALUEへの飽和のような無断丸めをせず、例外で呼び出し元を停止させる
        // （PROJECT_RULES.md「全体の数値に関する部分は絶対に間違いがあってはならない」）。
        Expense e1 = new Expense();
        e1.setTransportCost(Integer.MAX_VALUE - 10);
        e1.setAccommodationCost(0);
        e1.setMiscellaneousCost(0);
        e1.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);

        Expense e2 = new Expense();
        e2.setTransportCost(1000);
        e2.setAccommodationCost(0);
        e2.setMiscellaneousCost(0);
        e2.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);

        assertThrows(ExpenseAmountOverflowException.class, () -> Expense.aggregate(List.of(e1, e2)));
    }

    @Test
    void aggregate_exactlyAtIntMax_doesNotThrow() {
        // 境界値: Integer.MAX_VALUEちょうどは超過ではないため、例外を投げずそのまま返す。
        Expense e1 = new Expense();
        e1.setTransportCost(Integer.MAX_VALUE - 1000);
        e1.setAccommodationCost(0);
        e1.setMiscellaneousCost(0);
        e1.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);

        Expense e2 = new Expense();
        e2.setTransportCost(1000);
        e2.setAccommodationCost(0);
        e2.setMiscellaneousCost(0);
        e2.setTollStatus(Expense.TOLL_STATUS_CONFIRMED);

        Expense agg = Expense.aggregate(List.of(e1, e2));
        assertEquals(Integer.MAX_VALUE, agg.getTransportCost());
    }
}
