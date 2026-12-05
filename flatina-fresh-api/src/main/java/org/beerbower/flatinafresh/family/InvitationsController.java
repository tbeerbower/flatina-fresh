package org.beerbower.flatinafresh.family;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Invites the signed-in user sent, and family invites sent to them; send one, or cancel one. */
@RestController
@RequestMapping("/api/invitations")
@RequiredArgsConstructor
public class InvitationsController {
    private final InviteService inviteService;
    private final FamilyService familyService;
    private final FamilyRepository families;
    private final AppUserRepository users;

    /** {@code family}: invite them to your family (true) or to make an account with no family (false). */
    public record CreateRequest(@NotBlank @Email @Size(max = 254) String email, boolean family) {
    }

    public record InvitationsDto(List<InviteDto> sent, List<InviteDto> received) {
    }

    @GetMapping
    @Transactional(readOnly = true)
    public InvitationsDto list(Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        return new InvitationsDto(inviteService.sent(me).stream().map(i -> dto(i, null)).toList(),
                inviteService.received(me).stream().map(i -> dto(i, null)).toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public InviteDto create(Authentication authentication, @Valid @RequestBody CreateRequest request) {
        AppUser me = familyService.currentUser(authentication);
        InviteService.Created created = inviteService.create(me, request.email(), request.family());
        return dto(created.invite(), created.emailed());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void revoke(Authentication authentication, @PathVariable Long id) {
        inviteService.revoke(familyService.currentUser(authentication), id);
    }

    InviteDto dto(FamilyInvite i, Boolean emailed) {
        String familyName = i.getFamilyId() == null ? null
                : families.findById(i.getFamilyId()).map(Family::getName).orElse(null);
        String by = i.getCreatedBy() == null ? null : users.findById(i.getCreatedBy()).map(AppUser::name).orElse(null);
        return new InviteDto(i.getId(), i.getKind(), i.getEmail(), familyName, i.getToken(), inviteService.link(i), by, i.getCreatedBy(),
                i.getCreatedAt(), i.getExpiresAt(), emailed);
    }
}
