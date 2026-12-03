package org.beerbower.flatinafresh.week;

import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WeekService {
    private final PlanWeekRepository weeks;
    private final AppUserRepository users;

    /** The Monday of the week containing {@code date}. Weeks start on Monday. */
    public static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** The family's row for a week, created if there isn't one. */
    @Transactional
    public PlanWeek getOrCreate(Long familyId, LocalDate weekStart) {
        return weeks.findByFamilyIdAndWeekStart(familyId, weekStart)
                .orElseGet(() -> weeks.save(PlanWeek.of(familyId, weekStart)));
    }

    @Transactional(readOnly = true)
    public WeekStatusDto status(Long familyId, LocalDate weekStart) {
        return weeks.findByFamilyIdAndWeekStart(familyId, weekStart)
                .map(w -> WeekStatusDto.of(w, placedBy(w, new HashMap<>())))
                .orElseGet(() -> WeekStatusDto.empty(weekStart));
    }

    /** Statuses of the family's weeks from {@code first} to {@code last} (Mondays), by Monday. Missing weeks are left out. */
    @Transactional(readOnly = true)
    public Map<LocalDate, WeekStatusDto> statuses(Long familyId, LocalDate first, LocalDate last) {
        Map<Long, String> names = new HashMap<>();
        Map<LocalDate, WeekStatusDto> out = new HashMap<>();
        for (PlanWeek w : weeks.findByFamilyIdAndWeekStartBetween(familyId, first, last)) {
            out.put(w.getWeekStart(), WeekStatusDto.of(w, placedBy(w, names)));
        }
        return out;
    }

    private String placedBy(PlanWeek w, Map<Long, String> names) {
        if (w.getOrderedBy() == null) {
            return null;
        }
        return names.computeIfAbsent(w.getOrderedBy(), id -> users.findById(id).map(AppUser::name).orElse(null));
    }

    static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
