package org.beerbower.flatinafresh.week;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** A family's week beyond its meals: whether it's skipped, its grocery order, and the automatic meal pick. */
@Entity
@Table(name = "plan_week")
@Getter
@Setter
public class PlanWeek {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long familyId;
    /** The week's Monday. */
    private LocalDate weekStart;

    private boolean skipped;

    /** When the grocery order was marked as placed; null while it hasn't been. */
    private LocalDateTime orderedAt;
    private Long orderedBy;
    private String orderStore;
    private String orderNumber;
    private BigDecimal orderTotal;
    /** When the order is expected to arrive. */
    private LocalDate orderExpected;
    private String orderNotes;

    /** When the automatic pick looked at this week (it only ever looks once). */
    private LocalDateTime autoPickCheckedAt;
    /** True if the automatic pick added meals to this week. */
    private boolean autoPicked;

    public boolean isOrdered() {
        return orderedAt != null;
    }

    public static PlanWeek of(Long familyId, LocalDate weekStart) {
        PlanWeek w = new PlanWeek();
        w.setFamilyId(familyId);
        w.setWeekStart(weekStart);
        return w;
    }
}
