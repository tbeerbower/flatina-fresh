package org.beerbower.flatinafresh.week;

import org.beerbower.flatinafresh.rating.RatingService.Average;
import org.beerbower.flatinafresh.recipe.Recipe;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Higher-rated recipes are picked more often, but lower-rated and unrated ones still come up. */
class AutoPickWeightingTest {
    final AutoPickService service = new AutoPickService(null, null, null, null, null);

    static Recipe recipe(long id, String protein) {
        Recipe r = new Recipe();
        r.setId(id);
        r.setTitle("R" + id);
        r.setProtein(protein);
        return r;
    }

    @Test
    void weightDoublesPerStar() {
        assertThat(AutoPickService.weight(3)).isEqualTo(1.0);
        assertThat(AutoPickService.weight(5)).isEqualTo(4.0);
        assertThat(AutoPickService.weight(1)).isEqualTo(0.25);
        assertThat(AutoPickService.weight(4.5)).isCloseTo(2.83, within(0.01));
    }

    @Test
    void familyRatingWinsOverEveryonesAndUnratedIsNeutral() {
        List<Recipe> all = List.of(recipe(1, "beef"), recipe(2, "beef"), recipe(3, "beef"));
        Map<Long, Average> family = Map.of(1L, new Average(5, 1));
        Map<Long, Average> overall = Map.of(1L, new Average(1, 3), 2L, new Average(4, 2));
        Map<Long, Double> w = AutoPickService.weights(all, family, overall);
        assertThat(w).containsEntry(1L, 4.0).containsEntry(2L, 2.0).containsEntry(3L, 1.0);
    }

    @Test
    void higherRatedPickedMoreOftenWithinACategoryButNotAlways() {
        service.setRandom(new Random(42));
        List<Recipe> all = List.of(recipe(1, "beef"), recipe(2, "beef"), recipe(3, "beef"),
                recipe(4, "pork"), recipe(5, "chicken"), recipe(6, "seafood"));
        // Beef 1 loved, beef 2 unrated, beef 3 disliked
        Map<Long, Double> weights = AutoPickService.weights(all, Map.of(1L, new Average(5, 1), 3L, new Average(1, 1)),
                Map.of());
        Map<Long, Integer> counts = new HashMap<>();
        for (int i = 0; i < 4000; i++) {
            List<Recipe> chosen = service.choose(all, weights);
            assertThat(chosen).hasSize(3);
            assertThat(chosen.stream().map(AutoPickService::category).distinct()).hasSize(3);
            chosen.forEach(r -> counts.merge(r.getId(), 1, Integer::sum));
        }
        // Within beef the odds are 4 : 1 : 0.25
        assertThat(counts.get(1L)).isGreaterThan(counts.get(2L) * 3);
        assertThat(counts.get(2L)).isGreaterThan(counts.get(3L) * 2);
        assertThat(counts.get(3L)).isPositive();
    }

    @Test
    void aWellRatedCategoryComesUpMoreOften() {
        service.setRandom(new Random(7));
        List<Recipe> all = List.of(recipe(1, "beef"), recipe(2, "pork"), recipe(3, "chicken"), recipe(4, "seafood"),
                recipe(5, "vegetarian"), recipe(6, "lamb"));
        Map<Long, Double> weights = AutoPickService.weights(all, Map.of(4L, new Average(5, 2)), Map.of());
        Map<Long, Integer> counts = new HashMap<>();
        for (int i = 0; i < 3000; i++) {
            service.choose(all, weights).forEach(r -> counts.merge(r.getId(), 1, Integer::sum));
        }
        // Unweighted, each would come up half the time; the 5-star seafood comes up far more often
        assertThat(counts.get(4L)).isGreaterThan(2400);
        assertThat(counts.get(1L)).isBetween(900, 1800);
    }
}
