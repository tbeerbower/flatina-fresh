package org.beerbower.flatinafresh.user;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    /** Emails are stored lowercased: pass one through {@link AppUser#normalizeEmail}. */
    Optional<AppUser> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<AppUser> findByGoogleSubject(String googleSubject);

    boolean existsByAdminTrue();

    /** Accounts made before emails, which still sign in with their (then unique) username until they add one. */
    List<AppUser> findByUsernameIgnoreCaseAndEmailIsNull(String username);

    List<AppUser> findByFamilyIdOrderByFamilyJoinedAtAscIdAsc(Long familyId);

    /** The families someone is in now (real or personal): the ones whose weeks the hourly job looks at. */
    @org.springframework.data.jpa.repository.Query("select distinct u.familyId from AppUser u")
    List<Long> findCurrentFamilyIds();

    long countByFamilyId(Long familyId);
}
