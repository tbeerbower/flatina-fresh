package org.beerbower.flatinafresh.family;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A single-use invite link, sent to one email address. A FAMILY invite joins its family (a new account, or an existing
 * one switching families); an INDEPENDENT invite makes an account with no family (familyId is null).
 */
@Entity
@Table(name = "family_invite")
@Getter
@Setter
public class FamilyInvite {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    public static final String FAMILY = "FAMILY";
    public static final String INDEPENDENT = "INDEPENDENT";

    private Long familyId;
    private String kind = FAMILY;
    /** Lowercased. */
    private String email;
    private String token;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
    private LocalDateTime usedAt;
    private Long usedBy;

    public boolean isOpen(LocalDateTime now) {
        return usedAt == null && expiresAt.isAfter(now);
    }

    public boolean isFamilyInvite() {
        return FAMILY.equals(kind);
    }
}
