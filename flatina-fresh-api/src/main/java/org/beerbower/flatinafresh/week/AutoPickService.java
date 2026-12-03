package org.beerbower.flatinafresh.week;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.beerbower.flatinafresh.family.Family;
import org.beerbower.flatinafresh.family.FamilyRepository;
import org.beerbower.flatinafresh.plan.MealPlanEntry;
import org.beerbower.flatinafresh.plan.MealPlanRepository;
import org.beerbower.flatinafresh.recipe.Recipe;
import org.beerbower.flatinafresh.recipe.RecipeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Once a week starts, a family with no meals picked for the following week gets {@value #MEALS} picked for them:
 * at random, none from the week before it, each from a different category (beef, pork, poultry, seafood, veggie...).
 * Each week is only looked at once, so meals the family then changes or clears are never re-picked, and skipped weeks
 * are left alone.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AutoPickService {
    static final int MEALS = 3;

    private final FamilyRepository families;
    private final MealPlanRepository entries;
    private final RecipeRepository recipes;
    private final WeekService weekService;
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
        int picked = 0;
        for (Family family : families.findAll()) {
            if (pickFor(family.getId(), thisWeek, nextWeek, all, now)) {
                picked++;
            }
        }
        return picked;
    }

    boolean pickFor(Long familyId, LocalDate previousWeek, LocalDate week, List<Recipe> all, LocalDateTime now) {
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
        List<Recipe> chosen = choose(all.stream().filter(r -> !recent.contains(r.getId())).toList());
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
     * Up to {@value #MEALS} random recipes, each from a different category. If there are fewer categories than that,
     * the rest come from categories already used, so the week still gets {@value #MEALS} meals when it can.
     */
    List<Recipe> choose(List<Recipe> candidates) {
        Map<String, List<Recipe>> byCategory = new TreeMap<>();
        for (Recipe r : candidates) {
            byCategory.computeIfAbsent(category(r), k -> new ArrayList<>()).add(r);
        }
        List<String> categories = new ArrayList<>(byCategory.keySet());
        Collections.shuffle(categories, random);
        List<Recipe> chosen = new ArrayList<>();
        for (String c : categories) {
            if (chosen.size() == MEALS) {
                break;
            }
            List<Recipe> options = byCategory.get(c);
            chosen.add(options.get(random.nextInt(options.size())));
        }
        if (chosen.size() < MEALS) {
            List<Recipe> rest = new ArrayList<>(candidates);
            rest.removeAll(chosen);
            Collections.shuffle(rest, random);
            chosen.addAll(rest.subList(0, Math.min(MEALS - chosen.size(), rest.size())));
        }
        return chosen;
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
