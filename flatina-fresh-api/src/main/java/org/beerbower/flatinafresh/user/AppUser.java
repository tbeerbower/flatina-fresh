package org.beerbower.flatinafresh.user;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "app_user")
@Getter
@Setter
public class AppUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The name the app calls this person. Not unique, and not used to sign in. */
    private String username;
    /** Lowercased; unique. Null only for accounts made before emails, until they add one. */
    private String email;
    /** Null for an account made with Google sign-in that never set a password. */
    private String passwordHash;
    /** The Google account id ("sub") once this person has signed in with Google; unique. */
    private String googleSubject;
    private String displayName;
    private boolean admin;
    /**
     * The family whose meal plan this person sees: a real family, or (for an independent member) their own personal
     * family. Never null once the account is saved.
     */
    private Long familyId;
    /** This person's hidden one-person family, kept while they are in a real family. Null until first needed. */
    private Long personalFamilyId;
    /** When they joined their current family; the earliest to join is the most senior. */
    private LocalDateTime familyJoinedAt = LocalDateTime.now();
    private LocalDateTime createdAt = LocalDateTime.now();

    /** Days to get an email reminder to place the grocery order, e.g. "FRIDAY,SATURDAY"; null or blank = off. */
    private String reminderDays;
    /** Hour of the day (0-23, in {@link #timeZone}) to send reminders from. */
    private int reminderHour = 9;
    /** IANA time zone, e.g. America/New_York; null = the app's default zone. */
    private String timeZone;
    /** The last day (in the user's zone) reminders were looked at for this user, so they go out once a day. */
    private LocalDate lastReminderOn;

    public boolean hasPassword() {
        return passwordHash != null && !passwordHash.isBlank();
    }

    /** How the app addresses this person. */
    public String name() {
        return displayName == null || displayName.isBlank() ? username : displayName;
    }

    /** Sets the name shown in the app (kept in both columns). */
    public void rename(String name) {
        username = name;
        displayName = name;
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
