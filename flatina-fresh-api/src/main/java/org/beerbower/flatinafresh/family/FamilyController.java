package org.beerbower.flatinafresh.family;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The signed-in user's family: its members and open invites; starting one (for an independent member), leaving it,
 * and, for the family admin, renaming it, removing members and handing the admin role on.
 */
@RestController
@RequestMapping("/api/family")
@RequiredArgsConstructor
public class FamilyController {
    private final FamilyService familyService;
    private final InviteService inviteService;
    private final InvitationsController invitations;
    private final AppUserRepository users;

    public record MemberDto(Long id, String username, String displayName, String email, boolean you, boolean admin,
                            LocalDateTime joinedAt) {
    }

    /**
     * {@code independent} is true when the user is in no family: then id and name are null, members is just them,
     * and there are no invites. Members are listed most senior first.
     */
    public record FamilyDto(Long id, String name, boolean independent, boolean youAreAdmin, List<MemberDto> members,
                            List<InviteDto> invites) {
    }

    public record NameRequest(@NotBlank @Size(max = 200) String name) {
    }

    public record AdminRequest(@NotNull Long userId) {
    }

    @GetMapping
    @Transactional(readOnly = true)
    public FamilyDto get(Authentication authentication) {
        return dto(familyService.currentUser(authentication));
    }

    /** An independent member starts a family and becomes its admin. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public FamilyDto create(Authentication authentication, @Valid @RequestBody NameRequest request) {
        AppUser me = familyService.currentUser(authentication);
        familyService.createFamily(me, request.name());
        return dto(me);
    }

    @PutMapping
    @Transactional
    public FamilyDto rename(Authentication authentication, @Valid @RequestBody NameRequest request) {
        AppUser me = familyService.currentUser(authentication);
        managed(me).setName(request.name().trim());
        return dto(me);
    }

    /** Leave the family, back to your own plan. */
    @PostMapping("/leave")
    @Transactional
    public FamilyDto leave(Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        familyService.leave(me);
        return dto(me);
    }

    /** Family admin: hand the role to another member. */
    @PutMapping("/admin")
    @Transactional
    public FamilyDto transferAdmin(Authentication authentication, @Valid @RequestBody AdminRequest request) {
        AppUser me = familyService.currentUser(authentication);
        Family family = managed(me);
        familyService.transferAdmin(family, member(family, request.userId()));
        return dto(me);
    }

    /** Family admin: take someone out of the family. They keep their account, back on their own plan. */
    @DeleteMapping("/members/{id}")
    @Transactional
    public FamilyDto removeMember(Authentication authentication, @PathVariable Long id) {
        AppUser me = familyService.currentUser(authentication);
        Family family = managed(me);
        if (id.equals(me.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "To leave the family, use Leave family");
        }
        familyService.leave(member(family, id));
        return dto(me);
    }

    private FamilyDto dto(AppUser me) {
        Family family = familyService.realFamily(me);
        if (family == null) {
            return new FamilyDto(null, null, true, false,
                    List.of(new MemberDto(me.getId(), me.getUsername(), me.name(), me.getEmail(), true, false,
                            me.getFamilyJoinedAt())), List.of());
        }
        List<AppUser> members = familyService.members(family.getId());
        return new FamilyDto(family.getId(), family.getName(), false, me.getId().equals(family.getAdminId()),
                members.stream().map(u -> new MemberDto(u.getId(), u.getUsername(), u.name(), u.getEmail(),
                        u.getId().equals(me.getId()), u.getId().equals(family.getAdminId()), u.getFamilyJoinedAt()))
                        .toList(),
                inviteService.forFamily(family.getId()).stream().map(i -> invitations.dto(i, null)).toList());
    }

    /** The user's family, if they may run it (its admin, or an app admin in it). */
    private Family managed(AppUser me) {
        Family family = familyService.realFamily(me);
        if (family == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You aren't in a family");
        }
        if (!familyService.canManage(me, family)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the family admin can do that");
        }
        return family;
    }

    private AppUser member(Family family, Long userId) {
        return users.findById(userId).filter(u -> family.getId().equals(u.getFamilyId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Not in your family"));
    }
}
