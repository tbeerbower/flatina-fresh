package org.beerbower.flatinafresh.family;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.beerbower.flatinafresh.recipe.Recipe;
import org.beerbower.flatinafresh.recipe.RecipeRepository;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/**
 * Who is in which family. Everyone sees one family's meal plan: a real family's, or, for an independent member, the
 * plan of their own hidden personal family. Joining a real family hides the personal plan (it is kept as it was), and
 * leaving brings it back. A real family has one family admin; when the admin leaves, the most senior member (the
 * earliest to join) takes over, and when the last member leaves the family is deleted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FamilyService {
    private final AppUserRepository users;
    private final FamilyRepository families;
    private final FamilyInviteRepository invites;
    private final RecipeRepository recipes;
    private final Clock clock;

    /** The signed-in user. */
    public AppUser currentUser(Authentication authentication) {
        return users.findById(userId(authentication))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    /** The signed-in user's id (the authentication's name, set by the JWT filter). */
    public static Long userId(Authentication authentication) {
        if (authentication == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        try {
            return Long.parseLong(authentication.getName());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    /** The signed-in user's family, whose meal plan they see and edit. */
    public Long currentFamilyId(Authentication authentication) {
        return currentUser(authentication).getFamilyId();
    }

    public Family family(Long id) {
        return families.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Family not found"));
    }

    /** The real family the user is in, or null if they are independent. */
    public Family realFamily(AppUser user) {
        if (user.getFamilyId() == null) {
            return null;
        }
        Family family = family(user.getFamilyId());
        return family.isPersonal() ? null : family;
    }

    public boolean isIndependent(AppUser user) {
        return realFamily(user) == null;
    }

    /** Members of a family, most senior (earliest to join) first. */
    public List<AppUser> members(Long familyId) {
        return users.findByFamilyIdOrderByFamilyJoinedAtAscIdAsc(familyId);
    }

    /** Starts a new account (or one with no family yet) as an independent member, and saves it. */
    @Transactional
    public AppUser startFamily(AppUser user) {
        Long personal = personalFamilyId(user);
        user.setFamilyId(personal);
        user.setFamilyJoinedAt(now());
        AppUser saved = users.save(user);
        families.findById(personal).filter(f -> f.getCreatedBy() == null).ifPresent(f -> f.setCreatedBy(saved.getId()));
        return saved;
    }

    /** The user's personal family, made now if they have none. */
    private Long personalFamilyId(AppUser user) {
        if (user.getPersonalFamilyId() != null && families.existsById(user.getPersonalFamilyId())) {
            return user.getPersonalFamilyId();
        }
        Family family = new Family();
        family.setName(defaultName(user));
        family.setPersonal(true);
        family.setCreatedBy(user.getId());
        family = families.save(family);
        user.setPersonalFamilyId(family.getId());
        return family.getId();
    }

    /**
     * An independent member starts a family of their own and becomes its admin. Their personal plan, saved products
     * and order history become the new family's, so nothing they planned is lost.
     */
    @Transactional
    public Family createFamily(AppUser user, String name) {
        if (!isIndependent(user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Leave your family before starting a new one");
        }
        Family family = family(user.getFamilyId());
        family.setPersonal(false);
        family.setName(name.trim());
        family.setAdminId(user.getId());
        family.setCreatedBy(user.getId());
        family.setCreatedAt(now());
        user.setPersonalFamilyId(null);
        user.setFamilyJoinedAt(now());
        users.save(user);
        return family;
    }

    /**
     * Moves the user into a real family. If they were independent, their personal plan is kept, hidden, for if they
     * leave. If they were in another family they leave it (see {@link #afterLeaving}).
     */
    @Transactional
    public void join(AppUser user, Long familyId) {
        Family target = family(familyId);
        if (target.isPersonal()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That isn't a family");
        }
        if (familyId.equals(user.getFamilyId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You're already in " + target.getName());
        }
        Family old = realFamily(user);
        if (old == null && user.getFamilyId() != null) {
            user.setPersonalFamilyId(user.getFamilyId());
        }
        user.setFamilyId(familyId);
        user.setFamilyJoinedAt(now());
        users.saveAndFlush(user);
        if (target.getAdminId() == null) {
            target.setAdminId(user.getId());
        }
        if (old != null) {
            afterLeaving(old, user.getId());
        }
    }

    /** Takes the user out of their real family, back to their personal plan as they left it (or a new one). */
    @Transactional
    public void leave(AppUser user) {
        Family old = realFamily(user);
        if (old == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You aren't in a family");
        }
        user.setFamilyId(personalFamilyId(user));
        user.setFamilyJoinedAt(now());
        users.saveAndFlush(user);
        afterLeaving(old, user.getId());
    }

    /** Hands the family admin role to another member. */
    @Transactional
    public void transferAdmin(Family family, AppUser to) {
        if (!family.getId().equals(to.getFamilyId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, to.name() + " isn't in " + family.getName());
        }
        family.setAdminId(to.getId());
    }

    /**
     * After someone left a family: with no one left it is deleted; if the admin left, the most senior member takes
     * over.
     */
    private void afterLeaving(Family family, Long leaverId) {
        List<AppUser> remaining = members(family.getId());
        if (remaining.isEmpty()) {
            deleteFamily(family);
        } else if (family.getAdminId() == null || family.getAdminId().equals(leaverId)) {
            family.setAdminId(remaining.get(0).getId());
            log.info("Family {} admin passed to user {}", family.getId(), remaining.get(0).getId());
        }
    }

    /**
     * Deletes a family with its plan, order history, products and invites. Its family recipes go back to the people who
     * added them, as private recipes; those whose author's account is gone are deleted.
     */
    private void deleteFamily(Family family) {
        for (Recipe r : recipes.findByFamilyId(family.getId())) {
            if (Recipe.FAMILY.equals(r.getVisibility()) && (r.getOwnerId() == null || !users.existsById(r.getOwnerId()))) {
                recipes.delete(r);
            } else {
                if (Recipe.FAMILY.equals(r.getVisibility())) {
                    r.setVisibility(Recipe.PRIVATE);
                }
                r.setFamilyId(null);
            }
        }
        recipes.flush();
        families.delete(family);
        families.flush();
        log.info("Deleted family {}: its last member left", family.getId());
    }

    /**
     * Deletes an account. They leave their family first (so the admin role passes on, or an emptied family goes), their
     * private recipes and personal plan are deleted, and invites they sent stop working. Family and global recipes
     * they added stay.
     */
    @Transactional
    public void deleteAccount(AppUser user) {
        Family real = realFamily(user);
        Long personal = real == null ? user.getFamilyId() : user.getPersonalFamilyId();
        recipes.deleteAll(recipes.findByOwnerIdAndVisibility(user.getId(), Recipe.PRIVATE));
        invites.deleteAll(invites.findByCreatedByAndUsedAtIsNull(user.getId()));
        users.delete(user);
        users.flush();
        if (real != null) {
            afterLeaving(real, user.getId());
        }
        if (personal != null) {
            families.findById(personal).filter(Family::isPersonal).ifPresent(families::delete);
        }
    }

    /** Renames the user; a family still called by their old default name ("Old's family") follows the new name. */
    @Transactional
    public void rename(AppUser user, String name) {
        String oldDefault = defaultName(user);
        user.rename(name);
        for (Long id : new Long[]{user.getFamilyId(), user.getPersonalFamilyId()}) {
            if (id != null) {
                families.findById(id)
                        .filter(f -> f.getName().equals(oldDefault))
                        .ifPresent(f -> f.setName(defaultName(user)));
            }
        }
    }

    /** Whether the user runs their real family (or is an app admin, who may run any). */
    public boolean canManage(AppUser user, Family family) {
        return user.isAdmin() || user.getId().equals(family.getAdminId());
    }

    public Clock clock() {
        return clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /**
     * Only this week and later weeks can be changed. Weeks start on Monday; the server runs on UTC, so a week stays
     * open one extra day to cover Sunday evening in American time zones.
     */
    public boolean isEditable(LocalDate date) {
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return !monday.plusDays(7).isBefore(today());
    }

    public static String defaultName(AppUser user) {
        return user.name().trim() + "'s family";
    }
}
