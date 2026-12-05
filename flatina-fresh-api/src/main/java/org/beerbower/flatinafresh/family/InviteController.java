package org.beerbower.flatinafresh.family;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.security.AuthController;
import org.beerbower.flatinafresh.security.GoogleTokenVerifier;
import org.beerbower.flatinafresh.security.JwtService;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

/**
 * Behind an invite link. Anyone with the link can see what it is for and make an account from it (the token is the
 * credential, so it is single use and expires). Someone who already has an account signs in and accepts a family
 * invite with {@code /join}, or turns one sent to their email down with {@code /decline}.
 * <p>
 * The new account's email need not be the one the invite was sent to (people often have several, and a Google account
 * may use another), since only the person the link was sent to has it. An email that already has an account can't
 * make a second one: they sign in and accept instead.
 */
@RestController
@RequestMapping("/api/invites")
@RequiredArgsConstructor
public class InviteController {
    private final InviteService inviteService;
    private final FamilyRepository families;
    private final AppUserRepository users;
    private final FamilyService familyService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final GoogleTokenVerifier google;

    /**
     * {@code kind} is FAMILY or INDEPENDENT ({@code familyName} null). {@code accountExists}: the invited email already
     * has an account, so they should sign in to accept.
     */
    public record InviteInfo(String kind, String familyName, String invitedBy, String email, boolean accountExists,
                             LocalDateTime expiresAt) {
    }

    @GetMapping("/{token}")
    @Transactional(readOnly = true)
    public InviteInfo get(@PathVariable String token) {
        FamilyInvite invite = inviteService.open(token);
        String familyName = invite.getFamilyId() == null ? null
                : families.findById(invite.getFamilyId()).map(Family::getName).orElse(null);
        String invitedBy = invite.getCreatedBy() == null ? null
                : users.findById(invite.getCreatedBy()).map(AppUser::name).orElse(null);
        return new InviteInfo(invite.getKind(), familyName, invitedBy, invite.getEmail(),
                invite.getEmail() != null && users.existsByEmail(invite.getEmail()), invite.getExpiresAt());
    }

    /** {@code username} is the name the app calls them; they sign in with {@code email}. */
    public record AcceptRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 100) String username,
                                @NotBlank @Size(min = 8) String password) {
    }

    /** Creates the account (in the invite's family, or independent) and signs it in. */
    @PostMapping("/{token}/accept")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public AuthController.LoginResponse accept(@PathVariable String token, @Valid @RequestBody AcceptRequest request) {
        FamilyInvite invite = inviteService.open(token);
        if (users.existsByEmail(AppUser.normalizeEmail(request.email()))) {
            throw alreadyHasAccount(request.email(), invite);
        }
        AppUser user = new AppUser();
        AuthController.setEmail(users, user, request.email());
        user.rename(request.username().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        return create(invite, user);
    }

    /** {@code credential} is the ID token from Google's sign-in button; {@code username} defaults to the Google name. */
    public record AcceptWithGoogleRequest(@NotBlank String credential, @Size(max = 100) String username) {
    }

    /** Creates the account with Google (its verified email, no password) and signs it in. */
    @PostMapping("/{token}/accept-google")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public AuthController.LoginResponse acceptWithGoogle(@PathVariable String token,
                                                         @Valid @RequestBody AcceptWithGoogleRequest request) {
        FamilyInvite invite = inviteService.open(token);
        GoogleTokenVerifier.GoogleUser g = google.requireVerified(request.credential());
        if (users.findByGoogleSubject(g.subject()).isPresent() || users.existsByEmail(AppUser.normalizeEmail(g.email()))) {
            throw alreadyHasAccount(g.email(), invite);
        }
        AppUser user = new AppUser();
        AuthController.setEmail(users, user, g.email());
        user.rename(AuthController.nameFor(request.username(), g));
        user.setGoogleSubject(g.subject());
        return create(invite, user);
    }

    /** A signed-in member accepts a family invite: they join that family, leaving the one they're in. */
    @PostMapping("/{token}/join")
    @Transactional
    public AuthController.UserDto join(@PathVariable String token, Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        inviteService.join(me, token);
        return AuthController.UserDto.of(me);
    }

    /** A signed-in member turns down a family invite sent to their email. */
    @PostMapping("/{token}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void decline(@PathVariable String token, Authentication authentication) {
        inviteService.decline(familyService.currentUser(authentication), token);
    }

    private AuthController.LoginResponse create(FamilyInvite invite, AppUser user) {
        user = familyService.startFamily(user);
        if (invite.isFamilyInvite()) {
            familyService.join(user, invite.getFamilyId());
        }
        inviteService.markUsed(invite, user);
        return AuthController.LoginResponse.of(jwtService, user);
    }

    private static ResponseStatusException alreadyHasAccount(String email, FamilyInvite invite) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "There's already an account for " + email + ". "
                + (invite.isFamilyInvite() ? "Sign in with it, then open this link again to join."
                : "Sign in with it instead."));
    }
}
