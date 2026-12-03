package org.beerbower.flatinafresh.reminder;

import lombok.extern.slf4j.Slf4j;
import org.beerbower.flatinafresh.plan.MealPlanEntry;
import org.beerbower.flatinafresh.plan.MealPlanRepository;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.beerbower.flatinafresh.week.PlanWeek;
import org.beerbower.flatinafresh.week.PlanWeekRepository;
import org.beerbower.flatinafresh.week.WeekService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Emails people on the days they chose to place their grocery order. A reminder is about the order for the week that
 * starts on the next Monday (today's week, on a Monday), plus this week's order if it isn't marked as placed yet.
 * Weeks that are skipped or already ordered are left out, and nothing is sent when no order is open.
 */
@Slf4j
@Service
public class ReminderService {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US);

    private final AppUserRepository users;
    private final PlanWeekRepository weeks;
    private final MealPlanRepository entries;
    private final Mailer mailer;
    private final ZoneId defaultZone;
    private final String appUrl;

    public ReminderService(AppUserRepository users, PlanWeekRepository weeks, MealPlanRepository entries, Mailer mailer,
                           @Value("${app.time-zone}") String defaultZone, @Value("${app.url}") String appUrl) {
        this.users = users;
        this.weeks = weeks;
        this.entries = entries;
        this.mailer = mailer;
        this.defaultZone = ZoneId.of(defaultZone);
        this.appUrl = appUrl.replaceAll("/+$", "");
    }

    public record Email(String subject, String text) {
    }

    public ZoneId zone(AppUser user) {
        try {
            return user.getTimeZone() == null ? defaultZone : ZoneId.of(user.getTimeZone());
        } catch (DateTimeException e) {
            return defaultZone;
        }
    }

    public ZoneId defaultZone() {
        return defaultZone;
    }

    /** Sends the reminders due at {@code now}. Each person gets at most one a day. Returns how many were sent. */
    @Transactional
    public int run(Instant now) {
        if (!mailer.enabled()) {
            return 0;
        }
        int sent = 0;
        for (AppUser user : users.findAll()) {
            Set<DayOfWeek> days = days(user.getReminderDays());
            if (user.getEmail() == null || days.isEmpty()) {
                continue;
            }
            ZonedDateTime local = now.atZone(zone(user));
            LocalDate today = local.toLocalDate();
            if (!days.contains(today.getDayOfWeek()) || local.getHour() < user.getReminderHour()
                    || today.equals(user.getLastReminderOn())) {
                continue;
            }
            Optional<Email> email = compose(user, today, false);
            try {
                if (email.isPresent()) {
                    mailer.send(user.getEmail(), email.get().subject(), email.get().text());
                    sent++;
                }
                user.setLastReminderOn(today);
            } catch (RuntimeException e) {
                // Leave lastReminderOn alone so the next run tries again
                log.warn("Couldn't send the order reminder to user {}: {}", user.getId(), e.getMessage());
            }
        }
        return sent;
    }

    /** A test reminder for {@code user} right now, sent even if no order is open. */
    @Transactional(readOnly = true)
    public void sendTest(AppUser user, Instant now) {
        Email email = compose(user, now.atZone(zone(user)).toLocalDate(), true).orElseThrow();
        mailer.send(user.getEmail(), email.subject(), email.text());
    }

    /**
     * The reminder for {@code user} on {@code today}: empty when no order is open (unless {@code always}, for a test).
     */
    public Optional<Email> compose(AppUser user, LocalDate today, boolean always) {
        LocalDate thisWeek = WeekService.monday(today);
        LocalDate orderWeek = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        List<LocalDate> open = new ArrayList<>();
        for (LocalDate week : orderWeek.equals(thisWeek) ? List.of(thisWeek) : List.of(orderWeek, thisWeek)) {
            Optional<PlanWeek> status = weeks.findByFamilyIdAndWeekStart(user.getFamilyId(), week);
            if (status.map(s -> !s.isSkipped() && !s.isOrdered()).orElse(true)) {
                open.add(week);
            }
        }
        if (open.isEmpty() && !always) {
            return Optional.empty();
        }

        StringBuilder text = new StringBuilder("Hi ").append(user.name()).append(",\n\n");
        if (open.isEmpty()) {
            text.append("This is a test of your Flatina Fresh order reminders. Nothing needs ordering right now: ")
                    .append(label(orderWeek, thisWeek)).append(" is already ordered or skipped.\n\n");
        }
        for (int i = 0; i < open.size(); i++) {
            LocalDate week = open.get(i);
            if (i == 0) {
                text.append("Time to place the grocery order for ").append(label(week, thisWeek)).append(".\n");
            } else {
                text.append("The order for ").append(label(week, thisWeek))
                        .append(" isn't marked as placed yet either.\n");
            }
            List<MealPlanEntry> meals = entries.findInRange(user.getFamilyId(), week, week.plusDays(6));
            if (meals.isEmpty()) {
                text.append("No meals are picked for it yet: ").append(appUrl).append("/weeks/").append(week).append("\n");
            } else {
                text.append("Meals:\n");
                for (MealPlanEntry e : meals) {
                    text.append("  - ").append(e.getRecipe().getTitle()).append(" (").append(e.getServings())
                            .append(" servings)\n");
                }
                text.append("Shopping list: ").append(appUrl).append("/shopping?week=").append(week).append("\n");
            }
            text.append("Once it's ordered, mark it on ").append(appUrl).append("/weeks/").append(week)
                    .append(" and the reminders stop.\n\n");
        }
        text.append("You get these reminders on ").append(dayList(days(user.getReminderDays())))
                .append(". Change them at ").append(appUrl).append("/account\n");

        String subject;
        if (open.isEmpty()) {
            subject = "Test: Flatina Fresh order reminder";
        } else if (open.size() == 1) {
            subject = "Reminder: order groceries for " + label(open.get(0), thisWeek);
        } else {
            subject = "Reminder: order groceries for " + label(open.get(0), thisWeek) + " (this week's is still open)";
        }
        return Optional.of(new Email(subject, text.toString()));
    }

    /** "this week (Dec 7)" or "the week of Dec 14". */
    private static String label(LocalDate week, LocalDate thisWeek) {
        if (week.equals(thisWeek)) {
            return "this week (week of " + DAY.format(week) + ")";
        }
        return "the week of " + DAY.format(week);
    }

    private static String dayList(Set<DayOfWeek> days) {
        if (days.isEmpty()) {
            return "no days (they're off)";
        }
        List<String> names = days.stream().map(d -> d.getDisplayName(TextStyle.FULL, Locale.US)).toList();
        if (names.size() == 1) {
            return names.get(0);
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    /** Parses "FRIDAY,SATURDAY" into days, in week order (Monday first). Unknown names are ignored. */
    public static Set<DayOfWeek> days(String value) {
        Set<DayOfWeek> out = EnumSet.noneOf(DayOfWeek.class);
        if (value == null) {
            return out;
        }
        for (String part : value.split(",")) {
            try {
                out.add(DayOfWeek.valueOf(part.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                // ignore
            }
        }
        return out;
    }
}
