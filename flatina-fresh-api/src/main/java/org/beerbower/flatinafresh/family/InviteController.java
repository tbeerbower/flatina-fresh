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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

/**
 * Public endpoints behind an invite link: see which family it is for, then create an account in that family.
 * The token is the only credential, so it is single use and expires.
 */
@RestController
@RequestMapping("/api/invites")
@RequiredArgsConstructor
public class InviteController {
    private final FamilyInviteRepository invites;
    private final FamilyRepository families;
    private final AppUserRepository users;
    private final FamilyService familyService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final GoogleTokenVerifier google;

    public record InviteInfo(String familyName, String invitedBy, LocalDateTime expiresAt) {
    }

    /** {@code username} is the name the app calls them; they sign in with {@code email}. */
    public record AcceptRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 100) String username,
                                @NotBlank @Size(min = 8) String password) {
    }

    @GetMapping("/{token}")
    @Transactional(readOnly = true)
    public InviteInfo get(@PathVariable String token) {
        FamilyInvite invite = open(token);
        Family family = families.findById(invite.getFamilyId()).orElseThrow(this::gone);
        String invitedBy = invite.getCreatedBy() == null ? null
                : users.findById(invite.getCreatedBy()).map(FamilyController::name).orElse(null);
        return new InviteInfo(family.getName(), invitedBy, invite.getExpiresAt());
    }

    /** Creates the account in the invite's family and signs it in. */
    @PostMapping("/{token}/accept")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public AuthController.LoginResponse accept(@PathVariable String token, @Valid @RequestBody AcceptRequest request) {
        FamilyInvite invite = open(token);
        AppUser user = new AppUser();
        AuthController.setEmail(users, user, request.email());
        user.rename(request.username().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        return join(invite, user);
    }

    /** {@code credential} is the ID token from Google's sign-in button; {@code username} defaults to the Google name. */
    public record AcceptWithGoogleRequest(@NotBlank String credential, @Size(max = 100) String username) {
    }

    /** Creates the account with Google (its verified email, no password) in the invite's family and signs it in. */
    @PostMapping("/{token}/accept-google")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public AuthController.LoginResponse acceptWithGoogle(@PathVariable String token,
                                                         @Valid @RequestBody AcceptWithGoogleRequest request) {
        FamilyInvite invite = open(token);
        GoogleTokenVerifier.GoogleUser g = google.requireVerified(request.credential());
        if (users.findByGoogleSubject(g.subject()).isPresent() || users.existsByEmail(AppUser.normalizeEmail(g.email()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already have an account with " + g.email() + ". Sign in with Google instead.");
        }
        AppUser user = new AppUser();
        AuthController.setEmail(users, user, g.email());
        String name = request.username() != null && !request.username().isBlank() ? request.username()
                : g.name() != null && !g.name().isBlank() ? g.name() : g.email().substring(0, g.email().indexOf('@'));
        user.rename(name.trim().length() > 100 ? name.trim().substring(0, 100) : name.trim());
        user.setGoogleSubject(g.subject());
        return join(invite, user);
    }

    private AuthController.LoginResponse join(FamilyInvite invite, AppUser user) {
        user.setFamilyId(invite.getFamilyId());
        user = users.save(user);
        invite.setUsedAt(LocalDateTime.now(familyService.clock()));
        invite.setUsedBy(user.getId());
        return AuthController.LoginResponse.of(jwtService, user);
    }

    private FamilyInvite open(String token) {
        return invites.findByToken(token)
                .filter(i -> i.isOpen(LocalDateTime.now(familyService.clock())))
                .orElseThrow(this::gone);
    }

    private ResponseStatusException gone() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,
                "This invite link has expired or was already used. Ask for a new one.");
    }
}
