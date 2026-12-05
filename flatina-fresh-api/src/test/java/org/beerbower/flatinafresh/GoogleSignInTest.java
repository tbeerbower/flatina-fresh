package org.beerbower.flatinafresh;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.beerbower.flatinafresh.security.GoogleTokenVerifier;
import org.beerbower.flatinafresh.security.GoogleTokenVerifier.GoogleUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Google sign-in beside passwords. Google's token check is faked: {@code verify(token)} answers per test. */
@SpringBootTest(properties = "app.google.client-id=test-client.apps.googleusercontent.com")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GoogleSignInTest {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @MockitoSpyBean
    GoogleTokenVerifier google;

    String admin;

    @BeforeEach
    void login() throws Exception {
        admin = token(passwordLogin("admin@example.com", "test-password").andExpect(status().isOk()));
    }

    @Test
    void configHandsOutTheClientId() throws Exception {
        mvc.perform(get("/api/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.googleClientId").value("test-client.apps.googleusercontent.com"));
    }

    @Test
    void aPasswordAccountSignsInWithGoogleByVerifiedEmail() throws Exception {
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Pat.Both@gmail.com\",\"username\":\"Pat\",\"password\":\"pat-password\"}"))
                .andExpect(status().isCreated());
        doReturn(new GoogleUser("sub-pat", "pat.both@gmail.com", true, "Pat B")).when(google).verify("pat");
        doReturn(new GoogleUser("sub-pat", "pat.both@gmail.com", false, "Pat B")).when(google).verify("pat-unverified");
        doReturn(new GoogleUser("sub-other", "pat.both@gmail.com", true, "Other")).when(google).verify("pat-other");
        doReturn(new GoogleUser("sub-stranger", "stranger@gmail.com", true, "Stranger")).when(google).verify("stranger");

        // An email Google hasn't verified never signs in, even though an account uses it
        googleLogin("pat-unverified").andExpect(status().isUnauthorized());
        googleLogin("garbage").andExpect(status().isUnauthorized());
        // Google doesn't make accounts: those come from an admin or an invite
        googleLogin("stranger").andExpect(status().isForbidden())
                .andExpect(status().reason(org.hamcrest.Matchers.containsString("invite")));

        String viaGoogle = token(googleLogin("pat").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.displayName").value("Pat"))
                .andExpect(jsonPath("$.user.hasPassword").value(true))
                .andExpect(jsonPath("$.user.googleLinked").value(true)));
        String viaPassword = token(passwordLogin("pat.both@gmail.com", "pat-password").andExpect(status().isOk()));
        assertThat(me(viaGoogle).get("id")).isEqualTo(me(viaPassword).get("id"));
        // Signing in again still works, and once linked another Google account with that email can't take it over
        googleLogin("pat").andExpect(status().isOk());
        googleLogin("pat-other").andExpect(status().isForbidden());
    }

    @Test
    void anInviteCanBeAcceptedWithGoogleAndAPasswordAddedLater() throws Exception {
        doReturn(new GoogleUser("sub-gale", "gale@gmail.com", true, "Gale Google")).when(google).verify("gale");
        doReturn(new GoogleUser("sub-admin", "admin@example.com", true, "Admin")).when(google).verify("admin");
        // A family of its own, so other tests' families aren't touched
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"host@example.com\",\"username\":\"Host\",\"password\":\"host-password\"}"))
                .andExpect(status().isCreated());
        String host = token(passwordLogin("host@example.com", "host-password").andExpect(status().isOk()));
        mvc.perform(post("/api/family").header("Authorization", "Bearer " + host)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Host's family\"}"))
                .andExpect(status().isCreated());
        // Invited at another address: the link still works for whoever it was sent to
        String link = "/api/invites/" + json.readTree(mvc.perform(post("/api/invitations")
                        .header("Authorization", "Bearer " + host).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"gale@work.example.com\",\"family\":true}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();

        // Someone who already has an account is sent to sign in instead; the link stays good
        mvc.perform(post(link + "/accept-google").contentType(MediaType.APPLICATION_JSON)
                .content("{\"credential\":\"admin\"}")).andExpect(status().isConflict());
        String gale = token(mvc.perform(post(link + "/accept-google").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"credential\":\"gale\",\"username\":\"Gale\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.email").value("gale@gmail.com"))
                .andExpect(jsonPath("$.user.hasPassword").value(false)));
        mvc.perform(get(link)).andExpect(status().isNotFound());
        assertThat(json.readTree(mvc.perform(get("/api/family").header("Authorization", "Bearer " + gale))
                .andReturn().getResponse().getContentAsString()).get("members")).hasSize(2);

        // No password yet, so none signs in; setting one needs no current password
        passwordLogin("gale@gmail.com", "").andExpect(status().isBadRequest());
        passwordLogin("gale@gmail.com", "anything-at-all").andExpect(status().isUnauthorized());
        mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + gale)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"gale-password\"}"))
                .andExpect(status().isNoContent());
        passwordLogin("gale@gmail.com", "gale-password").andExpect(status().isOk());
        // From now on, changing it needs the current one
        mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + gale)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"sneaky-password\"}"))
                .andExpect(status().isBadRequest());
        googleLogin("gale").andExpect(status().isOk());
    }

    @Test
    void anAdminCanAddSomeoneWhoOnlyUsesGoogle() throws Exception {
        mvc.perform(post("/api/admin/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"robin@gmail.com\",\"username\":\"Robin\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hasPassword").value(false));
        doReturn(new GoogleUser("sub-robin", "robin@gmail.com", true, "Robin")).when(google).verify("robin");
        googleLogin("robin").andExpect(status().isOk());
    }

    private ResultActions googleLogin(String credential) throws Exception {
        return mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON)
                .content("{\"credential\":\"" + credential + "\"}"));
    }

    private ResultActions passwordLogin(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    private String token(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode me(String token) throws Exception {
        return json.readTree(mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }
}
