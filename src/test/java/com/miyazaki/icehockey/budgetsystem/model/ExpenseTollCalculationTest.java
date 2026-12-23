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
    void isLegacyUnconfirmedToll_false_whenCostIsZeroOrNull() {
        Expense e = new Expense();
        e.setTransportMethod("自家用車");
        e.setTransportCost(0);
        e.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertFalse(e.isLegacyUnconfirmedToll());

        Expense e2 = new Expense();
        e2.setTransportMethod("自家用車");
        e2.setTransportCost(null);
        e2.setTollStatus(Expense.TOLL_STATUS_LEGACY_UNCONFIRMED);
        assertFalse(e2.isLegacyUnconfirmedToll());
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
}
