package org.beerbower.flatinafresh.security;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Checks the ID token that Google's sign-in button hands the browser: signed by Google, not expired, and issued
 * for this app's OAuth client ID. Off (everything fails) when no client ID is configured.
 */
@Component
@Slf4j
public class GoogleTokenVerifier {

    /** A Google account, as the token describes it. {@code subject} is Google's stable id for the account. */
    public record GoogleUser(String subject, String email, boolean emailVerified, String name) {
    }

    private final String clientId;
    private volatile GoogleIdTokenVerifier verifier;

    public GoogleTokenVerifier(@Value("${app.google.client-id:}") String clientId) {
        this.clientId = clientId == null ? "" : clientId.trim();
    }

    public boolean enabled() {
        return !clientId.isEmpty();
    }

    /** The client ID the sign-in button needs, or null when Google sign-in is off. */
    public String clientId() {
        return enabled() ? clientId : null;
    }

    /** The account, or null if the token is invalid, expired or for another app. */
    public GoogleUser verify(String idToken) {
        if (!enabled() || idToken == null || idToken.isBlank()) {
            return null;
        }
        try {
            GoogleIdToken token = verifier().verify(idToken);
            if (token == null) {
                return null;
            }
            GoogleIdToken.Payload p = token.getPayload();
            return new GoogleUser(p.getSubject(), p.getEmail(), Boolean.TRUE.equals(p.getEmailVerified()),
                    (String) p.get("name"));
        } catch (Exception e) {
            log.warn("Google sign-in token could not be checked: {}", e.toString());
            return null;
        }
    }

    /**
     * The account behind a sign-in button credential, refusing a bad token and an email Google hasn't verified.
     * Accounts are matched by email, so an unverified one must never get through: anyone could claim it.
     */
    public GoogleUser requireVerified(String idToken) {
        if (!enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Google sign-in isn't set up on this server");
        }
        GoogleUser user = verify(idToken);
        if (user == null || user.subject() == null || user.email() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google sign-in failed. Please try again.");
        }
        if (!user.emailVerified()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Google hasn't verified " + user.email() + ", so it can't be used to sign in");
        }
        return user;
    }

    private GoogleIdTokenVerifier verifier() {
        if (verifier == null) {
            verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                    .setAudience(List.of(clientId))
                    .build();
        }
        return verifier;
    }
}
