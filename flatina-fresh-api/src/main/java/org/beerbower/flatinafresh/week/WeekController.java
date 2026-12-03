package org.beerbower.flatinafresh.week;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.user.AppUser;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.beerbower.flatinafresh.week.WeekService.trimToNull;

/** A week's grocery order and whether it's skipped. {@code start} may be any day of the week. */
@RestController
@RequestMapping("/api/weeks/{start}")
@RequiredArgsConstructor
public class WeekController {
    private final WeekService weekService;
    private final FamilyService familyService;

    /** Order details, all optional. */
    public record OrderRequest(@Size(max = 200) String store, @Size(max = 200) String orderNumber,
                               @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal total,
                               LocalDate expected, @Size(max = 1000) String notes) {
    }

    public record SkipRequest(@NotNull Boolean skipped) {
    }

    @GetMapping
    public WeekStatusDto get(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                             Authentication authentication) {
        return weekService.status(familyService.currentFamilyId(authentication), WeekService.monday(start));
    }

    /** Marks the week's grocery order as placed (or updates its details). Works for past weeks too. */
    @PutMapping("/order")
    @Transactional
    public WeekStatusDto placeOrder(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                    @Valid @RequestBody OrderRequest request, Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        PlanWeek week = weekService.getOrCreate(me.getFamilyId(), WeekService.monday(start));
        if (!week.isOrdered()) {
            week.setOrderedAt(LocalDateTime.now(familyService.clock()));
            week.setOrderedBy(me.getId());
        }
        week.setOrderStore(trimToNull(request.store()));
        week.setOrderNumber(trimToNull(request.orderNumber()));
        week.setOrderTotal(request.total());
        week.setOrderExpected(request.expected());
        week.setOrderNotes(trimToNull(request.notes()));
        return weekService.status(me.getFamilyId(), week.getWeekStart());
    }

    /** Un-marks the order (and forgets its details), so reminders count it as not placed again. */
    @DeleteMapping("/order")
    @Transactional
    public WeekStatusDto cancelOrder(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                     Authentication authentication) {
        Long familyId = familyService.currentFamilyId(authentication);
        PlanWeek week = weekService.getOrCreate(familyId, WeekService.monday(start));
        week.setOrderedAt(null);
        week.setOrderedBy(null);
        week.setOrderStore(null);
        week.setOrderNumber(null);
        week.setOrderTotal(null);
        week.setOrderExpected(null);
        week.setOrderNotes(null);
        return weekService.status(familyId, week.getWeekStart());
    }

    /** Skips a week (or un-skips it). Meals already picked stay; a skipped week gets no auto-pick and no reminders. */
    @PutMapping("/skip")
    @Transactional
    public WeekStatusDto skip(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                              @Valid @RequestBody SkipRequest request, Authentication authentication) {
        LocalDate monday = WeekService.monday(start);
        if (!familyService.isEditable(monday)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Past weeks can't be changed");
        }
        Long familyId = familyService.currentFamilyId(authentication);
        weekService.getOrCreate(familyId, monday).setSkipped(request.skipped());
        return weekService.status(familyId, monday);
    }
}
