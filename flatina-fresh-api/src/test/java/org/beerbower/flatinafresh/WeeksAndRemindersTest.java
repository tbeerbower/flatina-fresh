package org.beerbower.flatinafresh;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.plan.MealPlanEntry;
import org.beerbower.flatinafresh.plan.MealPlanRepository;
import org.beerbower.flatinafresh.reminder.Mailer;
import org.beerbower.flatinafresh.reminder.ReminderService;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.beerbower.flatinafresh.week.AutoPickService;
import org.beerbower.flatinafresh.week.PlanWeek;
import org.beerbower.flatinafresh.week.PlanWeekRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Week order status, skipping, the automatic meal pick and order reminders. Today is Thursday 2026-11-26. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WeeksAndRemindersTest {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @MockitoBean
    Mailer mailer;
    @Autowired
    AutoPickService autoPick;
    @Autowired
    ReminderService reminders;
    @Autowired
    MealPlanRepository entries;
    @Autowired
    PlanWeekRepository weeks;
    @Autowired
    AppUserRepository users;
    @Autowired
    FamilyService familyService;
    @Autowired
    TransactionTemplate tx;

    String token;
    AppUser admin;

    @BeforeEach
    void setUp() throws Exception {
        token = json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.com\",\"password\":\"test-password\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();
        admin = users.findByEmail("admin@example.com").orElseThrow();
        when(mailer.enabled()).thenReturn(true);
        String recipes = """
                [{"title":"Pick Beef 1","tags":"beef","ingredients":[],"steps":[]},
                 {"title":"Pick Beef 2","tags":"beef","ingredients":[],"steps":[]},
                 {"title":"Pick Pork","tags":"pork","ingredients":[],"steps":[]},
                 {"title":"Pick Chicken","tags":"chicken","ingredients":[],"steps":[]},
                 {"title":"Pick Turkey","tags":"turkey","ingredients":[],"steps":[]},
                 {"title":"Pick Salmon","tags":"seafood","ingredients":[],"steps":[]},
                 {"title":"Pick Veggie","tags":"vegetarian","ingredients":[],"steps":[]}]
                """;
        mvc.perform(multipart("/api/admin/recipes/import")
                        .file(new MockMultipartFile("recipes", "recipes.json", "application/json", recipes.getBytes()))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void markOrderPlacedWithDetailsAndUndoIt() throws Exception {
        JsonNode empty = getJson("/api/weeks/2027-03-03");
        assertThat(empty.get("start").asText()).isEqualTo("2027-03-01");
        assertThat(empty.get("order").isNull()).isTrue();

        JsonNode placed = json.readTree(send(put("/api/weeks/2027-03-01/order"),
                "{\"store\":\" Giant \",\"orderNumber\":\"A-123\",\"total\":142.5,\"expected\":\"2027-03-01\",\"notes\":\"\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode order = placed.get("order");
        assertThat(order.get("store").asText()).isEqualTo("Giant");
        assertThat(order.get("orderNumber").asText()).isEqualTo("A-123");
        assertThat(order.get("total").decimalValue()).isEqualByComparingTo("142.50");
        assertThat(order.get("expected").asText()).isEqualTo("2027-03-01");
        assertThat(order.get("notes").isNull()).isTrue();
        assertThat(order.get("placedBy").asText()).isEqualTo("admin");

        // The weeks carousel carries it
        JsonNode list = getJson("/api/plan/weeks?start=2027-02-22&count=2");
        assertThat(list.get(0).get("status").get("order").isNull()).isTrue();
        assertThat(list.get(1).get("status").get("order").get("store").asText()).isEqualTo("Giant");

        send(put("/api/weeks/2027-03-01/order"), "{\"total\":-1}").andExpect(status().isBadRequest());
        // Marking with no details at all is fine
        send(put("/api/weeks/2027-03-08/order"), "{}").andExpect(status().isOk());
        assertThat(getJson("/api/weeks/2027-03-08").get("order").isNull()).isFalse();

        mvc.perform(delete("/api/weeks/2027-03-01/order").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        assertThat(getJson("/api/weeks/2027-03-01").get("order").isNull()).isTrue();
    }

    @Test
    void skipOnlyThisWeekOrLater() throws Exception {
        send(put("/api/weeks/2026-11-16/skip"), "{\"skipped\":true}").andExpect(status().isBadRequest());
        send(put("/api/weeks/2027-03-15/skip"), "{\"skipped\":true}").andExpect(status().isOk());
        assertThat(getJson("/api/weeks/2027-03-15").get("skipped").asBoolean()).isTrue();
        send(put("/api/weeks/2027-03-15/skip"), "{\"skipped\":false}").andExpect(status().isOk());
        assertThat(getJson("/api/weeks/2027-03-15").get("skipped").asBoolean()).isFalse();
    }

    @Test
    void autoPicksThreeVariedMealsOnceAndNeverForSkippedWeeks() throws Exception {
        Long family = admin.getFamilyId();
        long beef1 = recipeId("Pick Beef 1");
        // This week (Apr 5) has Beef 1; next week (Apr 12) is empty
        plan("2027-04-05", beef1);
        LocalDateTime now = LocalDateTime.of(2027, 4, 5, 6, 0);
        autoPick.run(LocalDate.of(2027, 4, 5), now);

        List<MealPlanEntry> picked = week(family, "2027-04-12");
        assertThat(picked).hasSize(3);
        Set<String> categories = new HashSet<>();
        for (MealPlanEntry e : picked) {
            assertThat(e.getRecipe().getId()).isNotEqualTo(beef1);
            String p = e.getRecipe().getProtein();
            categories.add(p == null ? "other" : p.equals("turkey") ? "chicken" : p);
        }
        assertThat(categories).hasSize(3);
        assertThat(getJson("/api/weeks/2027-04-12").get("autoPicked").asBoolean()).isTrue();

        // Clearing them doesn't bring them back
        for (MealPlanEntry e : picked) {
            mvc.perform(delete("/api/plan/" + e.getId()).header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());
        }
        autoPick.run(LocalDate.of(2027, 4, 7), now.plusDays(2));
        assertThat(week(family, "2027-04-12")).isEmpty();

        // A week that already has meals is left as it is
        plan("2027-04-26", beef1);
        autoPick.run(LocalDate.of(2027, 4, 19), now.plusWeeks(2));
        assertThat(week(family, "2027-04-26")).hasSize(1);

        // A skipped week gets nothing
        send(put("/api/weeks/2027-05-03/skip"), "{\"skipped\":true}").andExpect(status().isOk());
        autoPick.run(LocalDate.of(2027, 4, 26), now.plusWeeks(3));
        assertThat(week(family, "2027-05-03")).isEmpty();
        assertThat(getJson("/api/weeks/2027-05-03").get("autoPicked").asBoolean()).isFalse();
    }

    @Test
    void remindersGoOutOnChosenDaysUntilTheOrderIsPlaced() throws Exception {
        JsonNode settings = json.readTree(send(put("/api/reminders"),
                "{\"days\":[\"friday\",\"SATURDAY\",\"SUNDAY\",\"MONDAY\"],\"hour\":9,\"timeZone\":\"America/New_York\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(settings.get("days").toString()).isEqualTo("[\"MONDAY\",\"FRIDAY\",\"SATURDAY\",\"SUNDAY\"]");
        assertThat(settings.get("emailEnabled").asBoolean()).isTrue();
        send(put("/api/reminders"), "{\"days\":[\"FUNDAY\"],\"hour\":9}").andExpect(status().isBadRequest());
        send(put("/api/reminders"), "{\"days\":[],\"hour\":9,\"timeZone\":\"Mars/Base\"}").andExpect(status().isBadRequest());
        plan("2027-06-14", recipeId("Pick Pork"));

        // Friday Jun 11, 8 AM in New York: too early
        assertThat(reminders.run(Instant.parse("2027-06-11T12:00:00Z"))).isZero();
        // 10 AM: next week's order, and this week's is still open too
        assertThat(reminders.run(Instant.parse("2027-06-11T14:00:00Z"))).isEqualTo(1);
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(mailer).send(eq("admin@example.com"), subject.capture(), text.capture());
        assertThat(subject.getValue()).contains("week of Jun 14").contains("this week's is still open");
        assertThat(text.getValue()).contains("Pick Pork").contains("/shopping?week=2027-06-14")
                .contains("week of Jun 7").contains("Monday, Friday, Saturday and Sunday");
        // Once a day
        assertThat(reminders.run(Instant.parse("2027-06-11T20:00:00Z"))).isZero();
        // Thursday isn't a reminder day
        assertThat(reminders.run(Instant.parse("2027-06-10T20:00:00Z"))).isZero();

        // Both orders placed: Saturday has nothing to say
        send(put("/api/weeks/2027-06-14/order"), "{}").andExpect(status().isOk());
        send(put("/api/weeks/2027-06-07/order"), "{}").andExpect(status().isOk());
        assertThat(reminders.run(Instant.parse("2027-06-12T14:00:00Z"))).isZero();

        // Monday Jun 21 with that week's order still open: a reminder for this week only
        clearInvocations(mailer);
        assertThat(reminders.run(Instant.parse("2027-06-21T14:00:00Z"))).isEqualTo(1);
        verify(mailer).send(eq("admin@example.com"), subject.capture(), anyString());
        assertThat(subject.getValue()).isEqualTo("Reminder: order groceries for this week (week of Jun 21)");

        // Skipped weeks get no reminders
        send(put("/api/weeks/2027-06-28/skip"), "{\"skipped\":true}").andExpect(status().isOk());
        send(put("/api/weeks/2027-06-21/order"), "{}").andExpect(status().isOk());
        assertThat(reminders.run(Instant.parse("2027-06-25T14:00:00Z"))).isZero();

        // A failed send is tried again on the next run
        clearInvocations(mailer);
        doThrow(new RuntimeException("SMTP down")).when(mailer).send(anyString(), anyString(), anyString());
        assertThat(reminders.run(Instant.parse("2027-07-02T14:00:00Z"))).isZero();
        doNothing().when(mailer).send(anyString(), anyString(), anyString());
        assertThat(reminders.run(Instant.parse("2027-07-02T15:00:00Z"))).isEqualTo(1);

        // Test email, and turning reminders off
        mvc.perform(post("/api/reminders/test").header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());
        send(put("/api/reminders"), "{\"days\":[],\"hour\":9}").andExpect(status().isOk());
        assertThat(reminders.run(Instant.parse("2027-07-09T14:00:00Z"))).isZero();
        when(mailer.enabled()).thenReturn(false);
        mvc.perform(post("/api/reminders/test").header("Authorization", "Bearer " + token))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void jobsNeedTheToken() throws Exception {
        // Keep the hourly run from picking meals into the week other tests plan by hand
        tx.executeWithoutResult(s -> {
            PlanWeek w = weeks.findByFamilyIdAndWeekStart(admin.getFamilyId(), LocalDate.parse("2026-11-30"))
                    .orElseGet(() -> PlanWeek.of(admin.getFamilyId(), LocalDate.parse("2026-11-30")));
            w.setAutoPickCheckedAt(LocalDateTime.now());
            weeks.save(w);
        });
        mvc.perform(post("/api/jobs/hourly")).andExpect(status().isForbidden());
        mvc.perform(post("/api/jobs/hourly").header("X-Job-Token", "nope")).andExpect(status().isForbidden());
        mvc.perform(post("/api/jobs/hourly").header("X-Job-Token", "test-job-token")).andExpect(status().isOk());
    }

    private List<MealPlanEntry> week(Long family, String monday) {
        LocalDate start = LocalDate.parse(monday);
        return tx.execute(s -> entries.findInRange(family, start, start.plusDays(6)));
    }

    private long recipeId(String title) throws Exception {
        for (JsonNode n : getJson("/api/recipes")) {
            if (n.get("title").asText().equals(title)) {
                return n.get("id").asLong();
            }
        }
        throw new AssertionError(title);
    }

    private void plan(String date, long recipeId) throws Exception {
        send(post("/api/plan"), "{\"date\":\"" + date + "\",\"recipeId\":" + recipeId + "}")
                .andExpect(status().isCreated());
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                               String body) throws Exception {
        return mvc.perform(req.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private JsonNode getJson(String url) throws Exception {
        return json.readTree(mvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }
}
