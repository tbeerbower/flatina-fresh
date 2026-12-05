package org.beerbower.flatinafresh.family;

import java.time.LocalDateTime;

/**
 * An open invite as its sender (or the family) sees it. {@code kind} is FAMILY or INDEPENDENT; {@code familyName} is
 * null for an independent invite. {@code emailed} is only set in the answer to making one: whether it went out by email.
 */
public record InviteDto(Long id, String kind, String email, String familyName, String token, String link,
                        String createdBy, Long createdById, LocalDateTime createdAt, LocalDateTime expiresAt, Boolean emailed) {
}
