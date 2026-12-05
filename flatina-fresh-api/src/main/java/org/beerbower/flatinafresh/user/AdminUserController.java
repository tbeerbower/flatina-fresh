package org.beerbower.flatinafresh.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.family.Family;
import org.beerbower.flatinafresh.family.FamilyRepository;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.security.AuthController;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** App admin user management: list, add, change name/email/password/admin flag, take out of a family, remove. */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final FamilyService familyService;
    private final FamilyRepository families;

    /** {@code familyName} is null for an independent member. */
    public record UserDto(Long id, String username, String displayName, String email, boolean admin,
                          LocalDateTime createdAt, boolean hasPassword, boolean googleLinked, String familyName,
                          boolean familyAdmin) {
        static UserDto of(AppUser u, Family family) {
            return new UserDto(u.getId(), u.getUsername(), u.name(), u.getEmail(), u.isAdmin(), u.getCreatedAt(),
                    u.hasPassword(), u.getGoogleSubject() != null, family == null ? null : family.getName(),
                    family != null && u.getId().equals(family.getAdminId()));
        }
    }

    private UserDto dto(AppUser u) {
        return UserDto.of(u, familyService.realFamily(u));
    }

    /**
     * {@code username} is the name the app calls them; they sign in with {@code email}. With no {@code password}
     * they can only sign in with Google (as that email) until they set one.
     */
    public record CreateUserRequest(@NotBlank @Email @Size(max = 254) String email,
                                    @NotBlank @Size(max = 100) String username,
                                    @Size(min = 8) String password, boolean admin) {
    }

    public record UpdateUserRequest(@Size(max = 100) String name, @Email @Size(max = 254) String email, Boolean admin,
                                    @Size(min = 8) String password) {
    }

    @GetMapping
    public List<UserDto> list() {
        Map<Long, Family> byId = families.findAll().stream().filter(f -> !f.isPersonal())
                .collect(Collectors.toMap(Family::getId, Function.identity()));
        return users.findAll().stream()
                .sorted(Comparator.comparing(u -> u.name().toLowerCase()))
                .map(u -> UserDto.of(u, byId.get(u.getFamilyId()))).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public UserDto create(@Valid @RequestBody CreateUserRequest request) {
        AppUser user = new AppUser();
        AuthController.setEmail(users, user, request.email());
        user.rename(request.username().trim());
        if (request.password() != null && !request.password().isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        user.setAdmin(request.admin());
        // Added here, a user starts independent (in no family); people join families with invites.
        return dto(familyService.startFamily(user));
    }

    @PutMapping("/{id}")
    @Transactional
    public UserDto update(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest request,
                          Authentication authentication) {
        AppUser user = find(id);
        if (request.name() != null && !request.name().isBlank()) {
            familyService.rename(user, request.name().trim());
        }
        if (request.email() != null && !request.email().isBlank()) {
            AuthController.setEmail(users, user, request.email());
        }
        if (request.admin() != null) {
            if (!request.admin() && user.getId().equals(FamilyService.userId(authentication))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can't remove your own admin access");
            }
            user.setAdmin(request.admin());
        }
        if (request.password() != null && !request.password().isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        return dto(user);
    }

    /** Takes someone out of their family, back to their own plan. */
    @PostMapping("/{id}/leave-family")
    @Transactional
    public UserDto leaveFamily(@PathVariable Long id) {
        AppUser user = find(id);
        familyService.leave(user);
        return dto(user);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable Long id, Authentication authentication) {
        AppUser user = find(id);
        if (user.getId().equals(FamilyService.userId(authentication))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can't remove your own account");
        }
        familyService.deleteAccount(user);
    }

    private AppUser find(Long id) {
        return users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
