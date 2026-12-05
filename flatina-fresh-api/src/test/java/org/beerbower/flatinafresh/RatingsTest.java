package org.beerbower.flatinafresh;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.security.JwtService;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Star ratings and comments on recipes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RatingsTest {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    AppUserRepository users;
    @Autowired
    FamilyService familyService;
    @Autowired
    JwtService jwt;

    String admin;
    long recipeId;

    @BeforeEach
    void setUp() throws Exception {
        admin = json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.com\",\"password\":\"test-password\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();
        String title = "Rated " + UUID.randomUUID();
        mvc.perform(multipart("/api/admin/recipes/import")
                        .file(new MockMultipartFile("recipes", "recipes.json", "application/json",
                                ("[{\"title\":\"" + title + "\",\"tags\":\"beef\",\"ingredients\":[],\"steps\":[]}]").getBytes()))
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());
        recipeId = summary(admin, title).get("id").asLong();
    }

    @Test
    void rateChangeAndRemoveWithFamilyAndEveryonesAverages() throws Exception {
        AppUser adminUser = users.findByEmail("admin@example.com").orElseThrow();
        AppUser pat = newUser("Pat", adminUser.getFamilyId());
        AppUser sam = newUser("Sam", null);
        try {
            rateAndSee(tokenFor(pat), tokenFor(sam));
        } finally {
            // Other tests count the admin's family members
            users.deleteById(pat.getId());
            users.deleteById(sam.getId());
            familyService.deleteIfEmpty(sam.getFamilyId());
        }
    }

    private void rateAndSee(String partner, String stranger) throws Exception {

        JsonNode none = getJson(admin, "/api/recipes/" + recipeId + "/ratings");
        assertThat(none.get("average").isNull()).isTrue();
        assertThat(none.get("mine").isNull()).isTrue();

        rate(admin, 5, "  So good!  ").andExpect(status().isOk());
        rate(partner, 4, "").andExpect(status().isOk());
        JsonNode after = json.readTree(rate(stranger, 1, "Too spicy for us").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(after.get("count").asLong()).isEqualTo(3);
        assertThat(after.get("average").asDouble()).isCloseTo(10.0 / 3, org.assertj.core.data.Offset.offset(0.001));
        assertThat(after.get("mine").get("stars").asInt()).isEqualTo(1);
        assertThat(after.get("ratings")).hasSize(3);

        // The family's average leaves out other families; comments are trimmed, blank ones dropped
        JsonNode mine = getJson(admin, "/api/recipes/" + recipeId + "/ratings");
        assertThat(mine.get("familyAverage").asDouble()).isEqualTo(4.5);
        assertThat(mine.get("familyCount").asLong()).isEqualTo(2);
        assertThat(mine.get("mine").get("comment").asText()).isEqualTo("So good!");
        assertThat(mine.get("mine").get("name").asText()).isEqualTo("admin");
        for (JsonNode r : mine.get("ratings")) {
            if (r.get("name").asText().equals("Pat")) {
                assertThat(r.get("comment").isNull()).isTrue();
                assertThat(r.get("mine").asBoolean()).isFalse();
            }
        }

        // Rating again changes it rather than adding another
        rate(admin, 3, "Better the first time").andExpect(status().isOk());
        JsonNode changed = getJson(admin, "/api/recipes/" + recipeId + "/ratings");
        assertThat(changed.get("count").asLong()).isEqualTo(3);
        assertThat(changed.get("mine").get("stars").asInt()).isEqualTo(3);

        // Recipe lists carry the averages and my own stars
        JsonNode summary = summary(admin, title());
        assertThat(summary.get("rating").asDouble()).isCloseTo(8.0 / 3, org.assertj.core.data.Offset.offset(0.001));
        assertThat(summary.get("ratingCount").asLong()).isEqualTo(3);
        assertThat(summary.get("familyRating").asDouble()).isEqualTo(3.5);
        assertThat(summary.get("myRating").asInt()).isEqualTo(3);
        assertThat(summary(stranger, title()).get("familyRating").asDouble()).isEqualTo(1.0);

        // Removing my rating
        mvc.perform(delete("/api/recipes/" + recipeId + "/ratings/mine").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk());
        JsonNode removed = getJson(admin, "/api/recipes/" + recipeId + "/ratings");
        assertThat(removed.get("count").asLong()).isEqualTo(2);
        assertThat(removed.get("mine").isNull()).isTrue();
        assertThat(summary(admin, title()).get("myRating").isNull()).isTrue();

        // Deleting the recipe deletes its ratings
        mvc.perform(delete("/api/recipes/" + recipeId).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/recipes/" + recipeId + "/ratings").header("Authorization", "Bearer " + admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void starsMustBeOneToFive() throws Exception {
        rate(admin, 0, null).andExpect(status().isBadRequest());
        rate(admin, 6, null).andExpect(status().isBadRequest());
        send(admin, put("/api/recipes/" + recipeId + "/ratings/mine"), "{\"comment\":\"no stars\"}")
                .andExpect(status().isBadRequest());
        send(admin, put("/api/recipes/" + recipeId + "/ratings/mine"),
                "{\"stars\":4,\"comment\":\"" + "x".repeat(2001) + "\"}").andExpect(status().isBadRequest());
        rate(admin, 5, null).andExpect(status().isOk());
        send(admin, put("/api/recipes/999999/ratings/mine"), "{\"stars\":4}").andExpect(status().isNotFound());
    }

    private String title() throws Exception {
        return json.readTree(mvc.perform(get("/api/recipes/" + recipeId).header("Authorization", "Bearer " + admin))
                .andReturn().getResponse().getContentAsString()).get("title").asText();
    }

    private AppUser newUser(String name, Long familyId) {
        AppUser u = new AppUser();
        u.rename(name);
        u.setEmail(name.toLowerCase() + "-" + UUID.randomUUID() + "@example.com");
        if (familyId == null) {
            return familyService.startFamily(u);
        }
        u.setFamilyId(familyId);
        return users.save(u);
    }

    private String tokenFor(AppUser user) {
        return jwt.issue(user.getId());
    }

    private org.springframework.test.web.servlet.ResultActions rate(String token, int stars, String comment)
            throws Exception {
        return send(token, put("/api/recipes/" + recipeId + "/ratings/mine"),
                json.writeValueAsString(java.util.Map.of("stars", stars, "comment", comment == null ? "" : comment)));
    }

    private org.springframework.test.web.servlet.ResultActions send(String token, MockHttpServletRequestBuilder req,
                                                                     String body) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode getJson(String token, String url) throws Exception {
        return json.readTree(mvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode summary(String token, String title) throws Exception {
        for (JsonNode r : getJson(token, "/api/recipes")) {
            if (r.get("title").asText().equals(title)) {
                return r;
            }
        }
        throw new AssertionError("No recipe " + title);
    }
}
