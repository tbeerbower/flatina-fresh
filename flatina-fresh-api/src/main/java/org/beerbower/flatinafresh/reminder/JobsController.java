package org.beerbower.flatinafresh.reminder;

import org.beerbower.flatinafresh.week.AutoPickService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Scheduled work, called hourly from outside (Cloud Scheduler: the API scales to zero, so it can't keep its own
 * timer). Every step is safe to repeat. Needs the X-Job-Token header to match JOB_TOKEN.
 */
@RestController
@RequestMapping("/api/jobs")
public class JobsController {
    private final AutoPickService autoPick;
    private final ReminderService reminders;
    private final Clock clock;
    private final String token;

    public JobsController(AutoPickService autoPick, ReminderService reminders, Clock clock,
                          @Value("${app.jobs.token:}") String token) {
        this.autoPick = autoPick;
        this.reminders = reminders;
        this.clock = clock;
        this.token = token;
    }

    public record JobResult(int weeksAutoPicked, int remindersSent) {
    }

    @PostMapping("/hourly")
    public JobResult hourly(@RequestHeader(value = "X-Job-Token", required = false) String given) {
        if (token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Jobs are off (no JOB_TOKEN)");
        }
        if (given == null || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                given.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Wrong job token");
        }
        Instant now = clock.instant();
        int picked = autoPick.run(now.atZone(reminders.defaultZone()).toLocalDate(),
                LocalDateTime.ofInstant(now, ZoneOffset.UTC));
        int sent = reminders.run(now);
        return new JobResult(picked, sent);
    }
}
