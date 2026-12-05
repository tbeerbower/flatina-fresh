package org.beerbower.flatinafresh.family;

import lombok.extern.slf4j.Slf4j;
import org.beerbower.flatinafresh.reminder.Mailer;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Invites. Accounts are made only from invites (unless an app admin turns on open sign-up). Any member can invite
 * someone, by email, to make an account with no family; a member of a family can also invite someone to the family,
 * whether or not they already have an account. Each invite:
 * <ul>
 * <li>is a link with a long random token, which works once and expires after {@value #INVITE_DAYS} days;</li>
 * <li>is addressed to one email, and is emailed there when the server has email set up (the link can also be copied
 * and sent any other way);</li>
 * <li>can be cancelled by whoever sent it, the family admin (for a family invite), or an app admin;</li>
 * <li>replaces an open invite from the same sender's family (or the same sender) to the same email.</li>
 * </ul>
 * Each person may have up to {@value #MAX_OPEN} open invites and make up to {@value #MAX_PER_DAY} a day; app admins
 * have no limit.
 */
@Slf4j
@Service
public class InviteService {
    public static final int INVITE_DAYS = 7;
    public static final int MAX_OPEN = 10;
    public static final int MAX_PER_DAY = 20;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final FamilyInviteRepository invites;
    private final AppUserRepository users;
    private final FamilyService familyService;
    private final Mailer mailer;
    private final String appUrl;

    public InviteService(FamilyInviteRepository invites, AppUserRepository users, FamilyService familyService,
                         Mailer mailer, @Value("${app.url}") String appUrl) {
        this.invites = invites;
        this.users = users;
        this.familyService = familyService;
        this.mailer = mailer;
        this.appUrl = appUrl.replaceAll("/+$", "");
    }

    public record Created(FamilyInvite invite, boolean emailed) {
    }

    /** Makes an invite from {@code sender} to {@code email}: to their family ({@code family}) or to make an account. */
    @Transactional
    public Created create(AppUser sender, String email, boolean family) {
        String to = AppUser.normalizeEmail(email);
        LocalDateTime now = now();
        Family f = null;
        Optional<AppUser> existing = users.findByEmail(to);
        if (family) {
            f = familyService.realFamily(sender);
            if (f == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "You aren't in a family. Start one, or invite them without a family.");
            }
            if (existing.isPresent() && f.getId().equals(existing.get().getFamilyId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, existing.get().name() + " is already in "
                        + f.getName());
            }
        } else if (existing.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, to + " already has an account."
                    + (familyService.realFamily(sender) != null ? " Invite them to your family instead." : ""));
        }
        if (to.equals(sender.getEmail())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That's your own email");
        }

        // A newer invite to the same person replaces the old one, so only one link is ever live per person and family
        Long familyId = f == null ? null : f.getId();
        for (FamilyInvite old : invites.findByEmailAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(to, now)) {
            boolean same = family ? familyId.equals(old.getFamilyId())
                    : !old.isFamilyInvite() && sender.getId().equals(old.getCreatedBy());
            if (same) {
                invites.delete(old);
            }
        }
        invites.flush();
        if (!sender.isAdmin()) {
            if (invites.findByCreatedByAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(sender.getId(), now).size()
                    >= MAX_OPEN) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You have " + MAX_OPEN
                        + " open invites. Cancel one, or wait for some to be used or expire.");
            }
            if (invites.countByCreatedByAndCreatedAtAfter(sender.getId(), now.minusDays(1)) >= MAX_PER_DAY) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "You've sent " + MAX_PER_DAY + " invites today. Try again tomorrow.");
            }
        }

        FamilyInvite invite = new FamilyInvite();
        invite.setKind(family ? FamilyInvite.FAMILY : FamilyInvite.INDEPENDENT);
        invite.setFamilyId(familyId);
        invite.setEmail(to);
        invite.setToken(newToken());
        invite.setCreatedBy(sender.getId());
        invite.setCreatedAt(now);
        invite.setExpiresAt(now.plusDays(INVITE_DAYS));
        invite = invites.save(invite);
        return new Created(invite, send(invite, sender, f, existing.isPresent()));
    }

    private boolean send(FamilyInvite invite, AppUser sender, Family family, boolean hasAccount) {
        if (!mailer.enabled()) {
            return false;
        }
        String link = link(invite);
        String subject = family != null
                ? sender.name() + " invited you to join " + family.getName() + " on Flatina Fresh"
                : sender.name() + " invited you to Flatina Fresh";
        StringBuilder text = new StringBuilder("Hi,\n\n").append(sender.name());
        if (family != null) {
            text.append(" invited you to join ").append(family.getName())
                    .append(" on Flatina Fresh, to plan meals and shop together.\n\n");
            text.append(hasAccount ? "Sign in and accept here: " : "Make your account and join here: ");
        } else {
            text.append(" invited you to Flatina Fresh, for planning meals and making shopping lists.\n\n")
                    .append("Make your account here: ");
        }
        text.append(link).append("\n\nThe link works once and expires in ").append(INVITE_DAYS)
                .append(" days. If you weren't expecting this, you can ignore it.\n");
        try {
            mailer.send(invite.getEmail(), subject, text.toString());
            return true;
        } catch (RuntimeException e) {
            log.warn("Could not email invite {}: {}", invite.getId(), e.getMessage());
            return false;
        }
    }

    public String link(FamilyInvite invite) {
        return appUrl + "/join/" + invite.getToken();
    }

    /** An open invite by its token, or 404. */
    @Transactional(readOnly = true)
    public FamilyInvite open(String token) {
        return invites.findByToken(token)
                .filter(i -> i.isOpen(now()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "This invite link has expired, was cancelled, or was already used. Ask for a new one."));
    }

    /** Marks the invite used by {@code user}. */
    public void markUsed(FamilyInvite invite, AppUser user) {
        invite.setUsedAt(now());
        invite.setUsedBy(user.getId());
        invites.save(invite);
    }

    /** An existing account accepts a family invite: they join the family (leaving the one they're in, if any). */
    @Transactional
    public void join(AppUser user, String token) {
        FamilyInvite invite = open(token);
        if (!invite.isFamilyInvite()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This invite is for making an account, and you already have one.");
        }
        familyService.join(user, invite.getFamilyId());
        markUsed(invite, user);
    }

    /** Turns down an invite addressed to the user's email. */
    @Transactional
    public void decline(AppUser user, String token) {
        FamilyInvite invite = open(token);
        if (invite.getEmail() == null || !invite.getEmail().equals(user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invite not found");
        }
        invites.delete(invite);
    }

    /** Cancels an invite: its sender, the family admin of its family, or an app admin may. */
    @Transactional
    public void revoke(AppUser user, Long id) {
        FamilyInvite invite = invites.findById(id).filter(i -> i.getUsedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invite not found"));
        Family family = familyService.realFamily(user);
        boolean allowed = user.isAdmin() || user.getId().equals(invite.getCreatedBy())
                || (family != null && family.getId().equals(invite.getFamilyId())
                && user.getId().equals(family.getAdminId()));
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Invite not found");
        }
        invites.delete(invite);
    }

    /** Open invites the user sent. */
    @Transactional(readOnly = true)
    public List<FamilyInvite> sent(AppUser user) {
        return invites.findByCreatedByAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(user.getId(), now());
    }

    /** Open family invites addressed to the user's email (other than to the family they're in). */
    @Transactional(readOnly = true)
    public List<FamilyInvite> received(AppUser user) {
        if (user.getEmail() == null) {
            return List.of();
        }
        return invites.findByEmailAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(user.getEmail(), now()).stream()
                .filter(FamilyInvite::isFamilyInvite)
                .filter(i -> !i.getFamilyId().equals(user.getFamilyId()))
                .toList();
    }

    /** Open invites to a family. */
    @Transactional(readOnly = true)
    public List<FamilyInvite> forFamily(Long familyId) {
        return invites.findByFamilyIdAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAt(familyId, now());
    }

    private LocalDateTime now() {
        return LocalDateTime.now(familyService.clock());
    }

    static String newToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
