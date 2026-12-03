package org.beerbower.flatinafresh.week;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlanWeekRepository extends JpaRepository<PlanWeek, Long> {
    Optional<PlanWeek> findByFamilyIdAndWeekStart(Long familyId, LocalDate weekStart);

    List<PlanWeek> findByFamilyIdAndWeekStartBetween(Long familyId, LocalDate first, LocalDate last);

    List<PlanWeek> findByFamilyIdAndWeekStartIn(Long familyId, Collection<LocalDate> weekStarts);
}
