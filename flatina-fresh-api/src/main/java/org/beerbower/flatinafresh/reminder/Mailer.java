package org.beerbower.flatinafresh.reminder;

/** Sends plain-text email. */
public interface Mailer {
    /** False when no mail server is configured; nothing is sent then. */
    boolean enabled();

    void send(String to, String subject, String text);
}
