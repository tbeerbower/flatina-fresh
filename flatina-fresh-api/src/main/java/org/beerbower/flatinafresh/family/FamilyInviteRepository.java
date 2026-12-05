package org.beerbower.flatinafresh.family;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface FamilyInviteRepository extends JpaRepository<FamilyInvite, Long> {
    Optional<FamilyInvite> findByToken(String token);

    List<FamilyInvite> findByFamilyIdAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(Long familyId,
                                                                                        LocalDateTime now);

    /** Open invites someone sent. */
    List<FamilyInvite> findByCreatedByAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(Long createdBy, LocalDateTime now);

    /** Open invites addressed to an email (lowercased). */
    List<FamilyInvite> findByEmailAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(String email, LocalDateTime now);

    /** Unused invites someone sent, expired or not. */
    List<FamilyInvite> findByCreatedByAndUsedAtIsNull(Long createdBy);

    /** How many invites someone made since a time, for the daily limit. */
    long countByCreatedByAndCreatedAtAfter(Long createdBy, LocalDateTime since);
}
