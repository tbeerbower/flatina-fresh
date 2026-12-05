package org.beerbower.flatinafresh.week;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.beerbower.flatinafresh.plan.MealPlanEntry;
import org.beerbower.flatinafresh.plan.MealPlanRepository;
import org.beerbower.flatinafresh.rating.RatingService;
import org.beerbower.flatinafresh.rating.RatingService.Average;
import org.beerbower.flatinafresh.recipe.Recipe;
import org.beerbower.flatinafresh.recipe.RecipeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/**
 * Once a week starts, a family with no meals picked for the following week gets {@value #MEALS} picked for them:
 * at random, none from the week before it, each from a different category (beef, pork, poultry, seafood, veggie...).
 * Higher-rated recipes are more likely to be picked, but not certain: see {@link #weight}.
 * Each week is only looked at once, so meals the family then changes or clears are never re-picked, and skipped weeks
 * are left alone.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AutoPickService {
    static final int MEALS = 3;
    /** The rating a recipe nobody has rated counts as, so new recipes still come up. */
    static final double NEUTRAL_RATING = 3.0;

    private final AppUserRepository users;
    private final MealPlanRepository entries;
    private final RecipeRepository recipes;
    private final WeekService weekService;
    private final RatingService ratings;
    private Random random = new Random();

    /** For tests: a seeded random. */
    void setRandom(Random random) {
        this.random = random;
    }

    /** Looks at next week for every family, given today's date. Returns how many weeks got meals. */
    @Transactional
    public int run(LocalDate today, LocalDateTime now) {
        LocalDate thisWeek = WeekService.monday(today);
        LocalDate nextWeek = thisWeek.plusWeeks(1);
        List<Recipe> all = recipes.findAll();
        Map<Long, Average> overall = ratings.averages();
        int picked = 0;
        // Families someone is in now: a personal plan hidden while its owner is in a family gets no picks
        for (Long familyId : users.findCurrentFamilyIds()) {
            List<Recipe> theirs = all.stream().filter(r -> Recipe.GLOBAL.equals(r.getVisibility())
                    || (Recipe.FAMILY.equals(r.getVisibility()) && familyId.equals(r.getFamilyId()))).toList();
            Map<Long, Double> weights = weights(theirs, ratings.familyAverages(familyId), overall);
            if (pickFor(familyId, thisWeek, nextWeek, theirs, weights, now)) {
                picked++;
            }
        }
        return picked;
    }

    boolean pickFor(Long familyId, LocalDate previousWeek, LocalDate week, List<Recipe> all,
                    Map<Long, Double> weights, LocalDateTime now) {
        PlanWeek status = weekService.getOrCreate(familyId, week);
        if (status.getAutoPickCheckedAt() != null) {
            return false;
        }
        status.setAutoPickCheckedAt(now);
        if (status.isSkipped() || !entries.findInRange(familyId, week, week.plusDays(6)).isEmpty()) {
            return false;
        }
        List<MealPlanEntry> previous = entries.findInRange(familyId, previousWeek, previousWeek.plusDays(6));
        Set<Long> recent = previous.stream().map(e -> e.getRecipe().getId()).collect(Collectors.toSet());
        List<Recipe> chosen = choose(all.stream().filter(r -> !recent.contains(r.getId())).toList(), weights);
        if (chosen.isEmpty()) {
            return false;
        }
        int servings = previous.isEmpty() ? 2 : previous.get(previous.size() - 1).getServings();
        for (Recipe r : chosen) {
            MealPlanEntry e = new MealPlanEntry();
            e.setFamilyId(familyId);
            e.setPlanDate(week);
            e.setRecipe(r);
            e.setServings(servings);
            entries.save(e);
        }
        status.setAutoPicked(true);
        log.info("Auto-picked {} meals for family {}, week of {}", chosen.size(), familyId, week);
        return true;
    }

    /**
     * How likely each recipe is to be picked, by recipe id. A recipe's rating is its family's average if anyone in the
     * family rated it, else everyone's average, else {@value #NEUTRAL_RATING}; its weight is 2^(rating - 3), so a
     * 5-star recipe is 4 times as likely as an unrated (or 3-star) one, and a 1-star recipe a quarter as likely.
     */
    static Map<Long, Double> weights(List<Recipe> all, Map<Long, Average> family, Map<Long, Average> overall) {
        Map<Long, Double> weights = new HashMap<>();
        for (Recipe r : all) {
            Average a = family.getOrDefault(r.getId(), overall.get(r.getId()));
            weights.put(r.getId(), weight(a == null ? NEUTRAL_RATING : a.stars()));
        }
        return weights;
    }

    static double weight(double rating) {
        return Math.pow(2, rating - NEUTRAL_RATING);
    }

    /**
     * Up to {@value #MEALS} random recipes, each from a different category, higher-weighted ones more likely. A
     * category's chance is its recipes' average weight, so every category stays in the running however many recipes it
     * has. If there are fewer categories than {@value #MEALS}, the rest come from categories already used, so the week
     * still gets {@value #MEALS} meals when it can.
     */
    List<Recipe> choose(List<Recipe> candidates, Map<Long, Double> weights) {
        ToDoubleFunction<Recipe> weightOf = r -> weights.getOrDefault(r.getId(), 1.0);
        Map<String, List<Recipe>> byCategory = new TreeMap<>();
        for (Recipe r : candidates) {
            byCategory.computeIfAbsent(category(r), k -> new ArrayList<>()).add(r);
        }
        Map<String, Double> categoryWeights = new TreeMap<>();
        byCategory.forEach((c, list) ->
                categoryWeights.put(c, list.stream().mapToDouble(weightOf).average().orElse(1.0)));
        List<String> categories = new ArrayList<>(categoryWeights.keySet());
        List<Recipe> chosen = new ArrayList<>();
        while (chosen.size() < MEALS && !categories.isEmpty()) {
            String c = pick(categories, categoryWeights::get);
            categories.remove(c);
            chosen.add(pick(byCategory.get(c), weightOf::applyAsDouble));
        }
        List<Recipe> rest = new ArrayList<>(candidates);
        rest.removeAll(chosen);
        while (chosen.size() < MEALS && !rest.isEmpty()) {
            Recipe r = pick(rest, weightOf::applyAsDouble);
            rest.remove(r);
            chosen.add(r);
        }
        return chosen;
    }

    /** One item at random, each as likely as its weight. */
    private <T> T pick(List<T> items, java.util.function.Function<T, Double> weight) {
        double total = 0;
        for (T item : items) {
            total += weight.apply(item);
        }
        double x = random.nextDouble() * total;
        for (T item : items) {
            x -= weight.apply(item);
            if (x < 0) {
                return item;
            }
        }
        return items.get(items.size() - 1);
    }

    /** The recipe's category for variety: its protein, with chicken and turkey both counting as poultry. */
    static String category(Recipe r) {
        String p = r.getProtein();
        if (p == null || p.isBlank()) {
            return "other";
        }
        return switch (p) {
            case "chicken", "turkey" -> "poultry";
            default -> p;
        };
    }
}
