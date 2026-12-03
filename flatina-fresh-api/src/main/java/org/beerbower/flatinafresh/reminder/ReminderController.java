package org.beerbower.flatinafresh.reminder;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.user.AppUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** The signed-in user's order reminder settings. */
@RestController
@RequestMapping("/api/reminders")
@RequiredArgsConstructor
public class ReminderController {
    private final FamilyService familyService;
    private final ReminderService reminders;
    private final Mailer mailer;

    /** {@code emailEnabled} is false when the server has no mail settings, so nothing would be sent. */
    public record ReminderSettings(List<String> days, int hour, String timeZone, boolean emailEnabled) {
    }

    public record ReminderRequest(@NotNull @Size(max = 7) List<String> days, @Min(0) @Max(23) int hour,
                                  @Size(max = 64) String timeZone) {
    }

    @GetMapping
    public ReminderSettings get(Authentication authentication) {
        return settings(familyService.currentUser(authentication));
    }

    @PutMapping
    @Transactional
    public ReminderSettings update(Authentication authentication, @Valid @RequestBody ReminderRequest request) {
        AppUser me = familyService.currentUser(authentication);
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String d : request.days()) {
            try {
                days.add(DayOfWeek.valueOf(d.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown day: " + d);
            }
        }
        if (request.timeZone() != null && !request.timeZone().isBlank()) {
            try {
                me.setTimeZone(ZoneId.of(request.timeZone().trim()).getId());
            } catch (DateTimeException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown time zone");
            }
        }
        boolean changed = !days.equals(ReminderService.days(me.getReminderDays())) || me.getReminderHour() != request.hour();
        me.setReminderDays(days.isEmpty() ? null : days.stream().map(Enum::name).collect(Collectors.joining(",")));
        me.setReminderHour(request.hour());
        if (changed) {
            // A new day or a later hour today can still send today's reminder
            me.setLastReminderOn(null);
        }
        return settings(me);
    }

    /** Sends a reminder to the signed-in user now, whether or not an order is open, to check email works. */
    @PostMapping("/test")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void test(Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        if (!mailer.enabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email isn't set up on the server yet");
        }
        if (me.getEmail() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add your email first");
        }
        try {
            reminders.sendTest(me, familyService.clock().instant());
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Couldn't send the email: " + e.getMessage());
        }
    }

    private ReminderSettings settings(AppUser me) {
        List<String> days = ReminderService.days(me.getReminderDays()).stream().map(Enum::name).toList();
        return new ReminderSettings(days, me.getReminderHour(), reminders.zone(me).getId(), mailer.enabled());
    }
}
