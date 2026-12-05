package org.beerbower.flatinafresh;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Invite-only accounts, independent members, family admins, switching families, and recipe visibility. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MembershipTest {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String admin;
    /** Keeps this test's emails apart from other tests' (they share one database). */
    String run;

    @BeforeEach
    void setUp() throws Exception {
        admin = login("admin@example.com", "test-password");
        run = UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void familiesHandTheAdminRoleOnAndPersonalPlansComeBack() throws Exception {
        long soup = globalRecipe("Membership Soup " + run);
        long stew = globalRecipe("Membership Stew " + run);
        String ann = newUser("Ann");
        String bob = newUser("Bob");

        // Bob plans on his own; Ann plans, then starts a family, which keeps her plan
        plan(bob, "2027-02-01", stew).andExpect(status().isCreated());
        plan(ann, "2027-02-01", soup).andExpect(status().isCreated());
        JsonNode family = body(send(ann, post("/api/family"), "{\"name\":\"Ann's crew\"}").andExpect(status().isCreated()));
        assertThat(family.get("independent").asBoolean()).isFalse();
        assertThat(family.get("youAreAdmin").asBoolean()).isTrue();
        assertThat(week(ann)).containsExactly("Membership Soup " + run);
        send(ann, post("/api/family"), "{\"name\":\"Another\"}").andExpect(status().isConflict());

        // Bob already has an account, so he accepts from inside the app, not by making a new one
        invite(ann, email("Bob"), true).andExpect(status().isCreated());
        String bobToken = sentTo(ann, email("Bob"));
        JsonNode info = body(mvc.perform(get("/api/invites/" + bobToken)).andExpect(status().isOk()));
        assertThat(info.get("accountExists").asBoolean()).isTrue();
        send(null, post("/api/invites/" + bobToken + "/accept"),
                "{\"email\":\"" + email("Bob") + "\",\"username\":\"Bob2\",\"password\":\"whatever-pass\"}")
                .andExpect(status().isConflict());
        mvc.perform(post("/api/invites/" + bobToken + "/join")).andExpect(status().isUnauthorized());
        JsonNode received = body(send(bob, get("/api/invitations"), null).andExpect(status().isOk())).get("received");
        assertThat(received).hasSize(1);
        assertThat(received.get(0).get("familyName").asText()).isEqualTo("Ann's crew");
        send(bob, post("/api/invites/" + bobToken + "/join"), null).andExpect(status().isOk());
        assertThat(body(send(bob, get("/api/invitations"), null)).get("received")).isEmpty();
        assertThat(week(bob)).containsExactly("Membership Soup " + run); // the family's plan; his own is hidden

        // Cara joins with a new account; members are listed most senior first
        invite(ann, email("Cara"), true).andExpect(status().isCreated());
        String cara = token(send(null, post("/api/invites/" + sentTo(ann, email("Cara")) + "/accept"),
                "{\"email\":\"" + email("Cara") + "\",\"username\":\"Cara\",\"password\":\"cara-password\"}")
                .andExpect(status().isCreated()));
        assertThat(names(body(send(cara, get("/api/family"), null)))).containsExactly("Ann", "Bob", "Cara");

        // Family recipes: any member can add one, and only the family sees it
        long pie = recipe(bob, "Bob's pie " + run, "FAMILY");
        long caraStew = recipe(cara, "Cara's stew " + run, "FAMILY");
        assertThat(titles(ann)).contains("Bob's pie " + run, "Cara's stew " + run);
        assertThat(titles(newUser("Outsider"))).doesNotContain("Bob's pie " + run);

        // Only the admin renames or removes; the admin can hand the role on
        send(bob, put("/api/family"), "{\"name\":\"Bob's crew\"}").andExpect(status().isForbidden());
        send(ann, put("/api/family"), "{\"name\":\"The crew\"}").andExpect(status().isOk());

        // The admin leaves: the most senior member (Bob) takes over. Ann's old plan went into the family, so hers is new
        send(ann, post("/api/family/leave"), null).andExpect(status().isOk());
        assertThat(body(send(ann, get("/api/family"), null)).get("independent").asBoolean()).isTrue();
        assertThat(week(ann)).isEmpty();
        JsonNode crew = body(send(bob, get("/api/family"), null));
        assertThat(crew.get("youAreAdmin").asBoolean()).isTrue();
        assertThat(names(crew)).containsExactly("Bob", "Cara");
        assertThat(titles(ann)).doesNotContain("Bob's pie " + run); // family recipes stay with the family

        // Bob leaves: he gets his own plan back as he left it, and Cara runs the family
        send(bob, post("/api/family/leave"), null).andExpect(status().isOk());
        assertThat(week(bob)).containsExactly("Membership Stew " + run);
        assertThat(body(send(cara, get("/api/family"), null)).get("youAreAdmin").asBoolean()).isTrue();
        assertThat(titles(bob)).doesNotContain("Bob's pie " + run);

        // The last member leaves: the family is deleted, and its recipes go back, private, to whoever added them
        send(cara, post("/api/family/leave"), null).andExpect(status().isOk());
        assertThat(body(send(bob, get("/api/recipes/" + pie), null)).get("visibility").asText()).isEqualTo("PRIVATE");
        assertThat(body(send(cara, get("/api/recipes/" + caraStew), null)).get("visibility").asText())
                .isEqualTo("PRIVATE");
        send(cara, get("/api/recipes/" + pie), null).andExpect(status().isNotFound());
    }

    @Test
    void joiningAnotherFamilyLeavesTheOldOneAndAdminsCanBeHandedOnOrRemoved() throws Exception {
        String dan = newUser("Dan");
        String eve = newUser("Eve");
        String fay = newUser("Fay");
        send(dan, post("/api/family"), "{\"name\":\"Dan's\"}").andExpect(status().isCreated());
        invite(dan, email("Eve"), true).andExpect(status().isCreated());
        send(eve, post("/api/invites/" + sentTo(dan, email("Eve")) + "/join"), null).andExpect(status().isOk());

        send(fay, post("/api/family"), "{\"name\":\"Fay's\"}").andExpect(status().isCreated());
        invite(fay, email("Dan"), true).andExpect(status().isCreated());
        send(dan, post("/api/invites/" + sentTo(fay, email("Dan")) + "/join"), null).andExpect(status().isOk());
        assertThat(body(send(dan, get("/api/family"), null)).get("name").asText()).isEqualTo("Fay's");
        JsonNode dans = body(send(eve, get("/api/family"), null));
        assertThat(dans.get("youAreAdmin").asBoolean()).isTrue(); // Dan was admin; Eve is all that's left
        assertThat(names(dans)).containsExactly("Eve");

        // Fay hands the role to Dan, who then removes Fay
        long danId = memberId(body(send(fay, get("/api/family"), null)), "Dan");
        long fayId = memberId(body(send(fay, get("/api/family"), null)), "Fay");
        send(dan, put("/api/family/admin"), "{\"userId\":" + fayId + "}").andExpect(status().isForbidden());
        send(fay, put("/api/family/admin"), "{\"userId\":" + danId + "}").andExpect(status().isOk());
        send(dan, delete("/api/family/members/" + fayId), null).andExpect(status().isOk());
        assertThat(body(send(fay, get("/api/family"), null)).get("independent").asBoolean()).isTrue();

        // An app admin deleting a family admin's account passes the role on too
        invite(dan, email("Gil"), true).andExpect(status().isCreated());
        String gil = token(send(null, post("/api/invites/" + sentTo(dan, email("Gil")) + "/accept"),
                "{\"email\":\"" + email("Gil") + "\",\"username\":\"Gil\",\"password\":\"gil-password\"}"));
        send(admin, delete("/api/admin/users/" + danId), null).andExpect(status().isNoContent());
        JsonNode left = body(send(gil, get("/api/family"), null));
        assertThat(left.get("youAreAdmin").asBoolean()).isTrue();
        assertThat(left.get("name").asText()).isEqualTo("Fay's");
    }

    @Test
    void recipesArePrivateFamilyOrGlobalAndGoingGlobalNeedsAnAppAdmin() throws Exception {
        String gus = newUser("Gus");
        String hal = newUser("Hal");
        long mine = recipe(gus, "Gus's secret " + run, null);
        JsonNode r = body(send(gus, get("/api/recipes/" + mine), null));
        assertThat(r.get("visibility").asText()).isEqualTo("PRIVATE");
        assertThat(r.get("canEdit").asBoolean()).isTrue();
        assertThat(r.get("canShareWithFamily").asBoolean()).isFalse(); // he's in no family
        send(gus, post("/api/recipes"), "{\"title\":\"x\",\"visibility\":\"FAMILY\"}").andExpect(status().isBadRequest());

        // No one else sees it, or its ratings, and no one else can plan it
        assertThat(titles(hal)).doesNotContain("Gus's secret " + run);
        assertThat(titles(admin)).doesNotContain("Gus's secret " + run);
        send(hal, get("/api/recipes/" + mine), null).andExpect(status().isNotFound());
        send(hal, get("/api/recipes/" + mine + "/ratings"), null).andExpect(status().isNotFound());
        send(hal, put("/api/recipes/" + mine + "/ratings/mine"), "{\"stars\":5}").andExpect(status().isNotFound());
        plan(hal, "2027-02-08", mine).andExpect(status().isNotFound());
        send(gus, put("/api/recipes/" + mine + "/ratings/mine"), "{\"stars\":4,\"comment\":\"mine\"}")
                .andExpect(status().isOk());

        // Asking for it to go global puts it in front of app admins, who can open it
        send(gus, post("/api/recipes/" + mine + "/share"), "{\"to\":\"GLOBAL\"}").andExpect(status().isOk());
        send(gus, post("/api/recipes/" + mine + "/share"), "{\"to\":\"GLOBAL\"}").andExpect(status().isBadRequest());
        assertThat(requestTitles()).contains("Gus's secret " + run);
        send(admin, get("/api/recipes/" + mine), null).andExpect(status().isOk());
        send(hal, get("/api/admin/recipes/requests"), null).andExpect(status().isForbidden());
        send(hal, get("/api/recipes/" + mine), null).andExpect(status().isNotFound());

        // Declined, it stays private; asked again and approved, everyone sees it and only app admins change it
        send(admin, post("/api/admin/recipes/requests/" + mine + "/decline"), null).andExpect(status().isNoContent());
        assertThat(requestTitles()).doesNotContain("Gus's secret " + run);
        send(gus, post("/api/recipes/" + mine + "/share"), "{\"to\":\"GLOBAL\"}").andExpect(status().isOk());
        send(admin, post("/api/admin/recipes/requests/" + mine + "/approve"), null).andExpect(status().isNoContent());
        assertThat(titles(hal)).contains("Gus's secret " + run);
        assertThat(body(send(hal, get("/api/recipes/" + mine + "/ratings"), null)).get("ratings")).hasSize(1);
        JsonNode global = body(send(gus, get("/api/recipes/" + mine), null));
        assertThat(global.get("visibility").asText()).isEqualTo("GLOBAL");
        assertThat(global.get("canEdit").asBoolean()).isFalse();
        send(gus, put("/api/recipes/" + mine), "{\"title\":\"Renamed\"}").andExpect(status().isForbidden());
        send(gus, delete("/api/recipes/" + mine), null).andExpect(status().isForbidden());
        send(admin, put("/api/recipes/" + mine), "{\"title\":\"Gus's secret " + run + "\"}").andExpect(status().isOk());

        // In a family, a private recipe can be shared with it. One put on the plan can be opened by the family
        send(gus, post("/api/family"), "{\"name\":\"Gus's\"}").andExpect(status().isCreated());
        invite(gus, email("Hal"), true).andExpect(status().isCreated());
        send(hal, post("/api/invites/" + sentTo(gus, email("Hal")) + "/join"), null).andExpect(status().isOk());
        long onPlan = recipe(gus, "Gus's planned " + run, "PRIVATE");
        plan(gus, "2027-02-08", onPlan).andExpect(status().isCreated());
        assertThat(titles(hal)).doesNotContain("Gus's planned " + run);
        send(hal, get("/api/recipes/" + onPlan), null).andExpect(status().isOk());
        send(hal, put("/api/recipes/" + onPlan), "{\"title\":\"Hal's now\"}").andExpect(status().isForbidden());
        send(hal, post("/api/recipes/" + onPlan + "/share"), "{\"to\":\"FAMILY\"}").andExpect(status().isBadRequest());
        send(gus, post("/api/recipes/" + onPlan + "/share"), "{\"to\":\"FAMILY\"}").andExpect(status().isOk());
        assertThat(titles(hal)).contains("Gus's planned " + run);
        send(hal, put("/api/recipes/" + onPlan), "{\"title\":\"Gus's planned " + run + "\",\"notes\":\"by Hal\"}")
                .andExpect(status().isOk());
        send(hal, delete("/api/recipes/" + onPlan), null).andExpect(status().isForbidden()); // not his, not admin
        // A family recipe can be put up for global by any member
        send(hal, post("/api/recipes/" + onPlan + "/share"), "{\"to\":\"GLOBAL\"}").andExpect(status().isOk());
        send(hal, delete("/api/recipes/" + onPlan + "/share"), null).andExpect(status().isOk());
        send(gus, delete("/api/recipes/" + onPlan), null).andExpect(status().isNoContent());
    }

    @Test
    void invitesAreSingleUseAddressedAndLimited() throws Exception {
        String ida = newUser("Ida");
        // Independent invites: anyone can send them, but not to someone who already has an account
        invite(ida, "admin@example.com", false).andExpect(status().isConflict());
        invite(ida, email("Jay"), true).andExpect(status().isBadRequest()); // no family to invite to
        invite(ida, email("Jay"), false).andExpect(status().isCreated());
        String first = sentTo(ida, email("Jay"));
        invite(ida, email("Jay"), false).andExpect(status().isCreated()); // a new one replaces the old
        String second = sentTo(ida, email("Jay"));
        assertThat(second).isNotEqualTo(first);
        mvc.perform(get("/api/invites/" + first)).andExpect(status().isNotFound());
        JsonNode info = body(mvc.perform(get("/api/invites/" + second)).andExpect(status().isOk()));
        assertThat(info.get("kind").asText()).isEqualTo("INDEPENDENT");
        assertThat(info.get("familyName").isNull()).isTrue();
        String jay = token(send(null, post("/api/invites/" + second + "/accept"),
                "{\"email\":\"" + email("Jay") + "\",\"username\":\"Jay\",\"password\":\"jay-password\"}")
                .andExpect(status().isCreated()));
        assertThat(body(send(jay, get("/api/family"), null)).get("independent").asBoolean()).isTrue();
        send(jay, post("/api/invites/" + second + "/join"), null).andExpect(status().isNotFound()); // used

        // The person invited can turn a family invite down; the sender (and no one else) can cancel one
        send(jay, post("/api/family"), "{\"name\":\"Jay's\"}").andExpect(status().isCreated());
        invite(jay, email("Ida"), true).andExpect(status().isCreated());
        String toIda = sentTo(jay, email("Ida"));
        send(newUser("Kim"), post("/api/invites/" + toIda + "/decline"), null).andExpect(status().isNotFound());
        send(ida, post("/api/invites/" + toIda + "/decline"), null).andExpect(status().isNoContent());
        mvc.perform(get("/api/invites/" + toIda)).andExpect(status().isNotFound());
        invite(jay, email("Lee"), false).andExpect(status().isCreated());
        long leeId = body(send(jay, get("/api/invitations"), null)).get("sent").get(0).get("id").asLong();
        send(ida, delete("/api/invitations/" + leeId), null).andExpect(status().isNotFound());
        send(jay, delete("/api/invitations/" + leeId), null).andExpect(status().isNoContent());

        // Up to 10 open invites at a time
        for (int i = 0; i < 10; i++) {
            invite(ida, "friend" + i + "-" + run + "@example.com", false).andExpect(status().isCreated());
        }
        invite(ida, "one-too-many-" + run + "@example.com", false).andExpect(status().isTooManyRequests());
    }

    @Test
    void openSignUpIsAnAdminSettingThatStartsOff() throws Exception {
        String signup = "{\"email\":\"" + email("Max") + "\",\"username\":\"Max\",\"password\":\"max-password\"}";
        assertThat(body(mvc.perform(get("/api/auth/config"))).get("openSignup").asBoolean()).isFalse();
        send(null, post("/api/auth/signup"), signup).andExpect(status().isForbidden());
        String someone = newUser("Ned");
        send(someone, put("/api/admin/settings"), "{\"openSignup\":true}").andExpect(status().isForbidden());
        send(admin, put("/api/admin/settings"), "{\"openSignup\":true}").andExpect(status().isOk());
        try {
            assertThat(body(mvc.perform(get("/api/auth/config"))).get("openSignup").asBoolean()).isTrue();
            String max = token(send(null, post("/api/auth/signup"), signup).andExpect(status().isCreated()));
            assertThat(body(send(max, get("/api/family"), null)).get("independent").asBoolean()).isTrue();
            send(null, post("/api/auth/signup"), signup).andExpect(status().isConflict());
        } finally {
            send(admin, put("/api/admin/settings"), "{\"openSignup\":false}").andExpect(status().isOk());
        }
    }

    // --- helpers ---

    private String email(String name) {
        return name.toLowerCase() + "-" + run + "@example.com";
    }

    /** A new independent account (made by the app admin), signed in. */
    private String newUser(String name) throws Exception {
        send(admin, post("/api/admin/users"), "{\"email\":\"" + email(name) + "\",\"username\":\"" + name
                + "\",\"password\":\"" + name.toLowerCase() + "-password\"}").andExpect(status().isCreated());
        return login(email(name), name.toLowerCase() + "-password");
    }

    private String login(String email, String password) throws Exception {
        return token(send(null, post("/api/auth/login"),
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}").andExpect(status().isOk()));
    }

    private ResultActions invite(String bearer, String email, boolean family) throws Exception {
        return send(bearer, post("/api/invitations"), "{\"email\":\"" + email + "\",\"family\":" + family + "}");
    }

    /** The token of the open invite {@code bearer} sent to {@code email}. */
    private String sentTo(String bearer, String email) throws Exception {
        for (JsonNode i : body(send(bearer, get("/api/invitations"), null)).get("sent")) {
            if (i.get("email").asText().equals(email)) {
                return i.get("token").asText();
            }
        }
        throw new AssertionError("No invite to " + email);
    }

    private long globalRecipe(String title) throws Exception {
        return recipe(admin, title, "GLOBAL");
    }

    private long recipe(String bearer, String title, String visibility) throws Exception {
        String v = visibility == null ? "" : ",\"visibility\":\"" + visibility + "\"";
        return body(send(bearer, post("/api/recipes"), "{\"title\":\"" + title + "\"" + v + "}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions plan(String bearer, String date, long recipeId) throws Exception {
        return send(bearer, post("/api/plan"), "{\"date\":\"" + date + "\",\"recipeId\":" + recipeId + "}");
    }

    /** Titles on the plan for the week of 2027-02-01. */
    private List<String> week(String bearer) throws Exception {
        List<String> titles = new ArrayList<>();
        for (JsonNode e : body(send(bearer, get("/api/plan?start=2027-02-01&end=2027-02-07"), null))) {
            titles.add(e.get("recipeTitle").asText());
        }
        return titles;
    }

    private List<String> titles(String bearer) throws Exception {
        List<String> titles = new ArrayList<>();
        for (JsonNode r : body(send(bearer, get("/api/recipes"), null).andExpect(status().isOk()))) {
            titles.add(r.get("title").asText());
        }
        return titles;
    }

    private List<String> requestTitles() throws Exception {
        List<String> titles = new ArrayList<>();
        for (JsonNode r : body(send(admin, get("/api/admin/recipes/requests"), null).andExpect(status().isOk()))) {
            titles.add(r.get("title").asText());
        }
        return titles;
    }

    private static List<String> names(JsonNode family) {
        List<String> names = new ArrayList<>();
        family.get("members").forEach(m -> names.add(m.get("displayName").asText()));
        return names;
    }

    private static long memberId(JsonNode family, String name) {
        for (JsonNode m : family.get("members")) {
            if (m.get("displayName").asText().equals(name)) {
                return m.get("id").asLong();
            }
        }
        throw new AssertionError("No member " + name);
    }

    private ResultActions send(String bearer, MockHttpServletRequestBuilder request, String content) throws Exception {
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        if (content != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(content);
        }
        return mvc.perform(request);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String token(ResultActions result) throws Exception {
        return body(result).get("token").asText();
    }
}
