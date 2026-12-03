package org.beerbower.flatinafresh.week;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A week's status. {@code order} is null until the grocery order is marked as placed.
 * {@code autoPicked} says the automatic pick chose this week's meals.
 */
public record WeekStatusDto(LocalDate start, boolean skipped, boolean autoPicked, OrderDto order) {

    public record OrderDto(LocalDateTime placedAt, String placedBy, String store, String orderNumber,
                           BigDecimal total, LocalDate expected, String notes) {
    }

    public static WeekStatusDto empty(LocalDate start) {
        return new WeekStatusDto(start, false, false, null);
    }

    public static WeekStatusDto of(PlanWeek w, String placedBy) {
        OrderDto order = w.isOrdered()
                ? new OrderDto(w.getOrderedAt(), placedBy, w.getOrderStore(), w.getOrderNumber(), w.getOrderTotal(),
                w.getOrderExpected(), w.getOrderNotes())
                : null;
        return new WeekStatusDto(w.getWeekStart(), w.isSkipped(), w.isAutoPicked(), order);
    }
}
