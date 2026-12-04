package org.beerbower.flatinafresh.rating;

import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.recipe.NotFoundException;
import org.beerbower.flatinafresh.recipe.RecipeRepository;
import org.beerbower.flatinafresh.user.AppUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Star ratings and comments on recipes, and the averages that the recipe lists and the automatic pick use. */
@Service
@RequiredArgsConstructor
public class RatingService {
    private final RecipeRatingRepository ratings;
    private final RecipeRepository recipes;
    private final Clock clock;

    /** An average and how many ratings it is over. */
    public record Average(double stars, long count) {
    }

    public record RatingDto(Long userId, String name, int stars, String comment, LocalDateTime updatedAt,
                            boolean mine) {
    }

    /** A recipe's ratings: everyone's average, the family's average (null if no one in it rated), mine, and all. */
    public record RecipeRatingsDto(Double average, long count, Double familyAverage, long familyCount,
                                   RatingDto mine, List<RatingDto> ratings) {
    }

    @Transactional(readOnly = true)
    public RecipeRatingsDto forRecipe(Long recipeId, AppUser me) {
        requireRecipe(recipeId);
        List<RatingDto> all = ratings.findWithNames(recipeId).stream().map(row -> {
            RecipeRating r = (RecipeRating) row[0];
            String display = (String) row[2];
            String name = StringUtils.hasText(display) ? display : (String) row[1];
            return new RatingDto(r.getUserId(), name, r.getStars(), r.getComment(), r.getUpdatedAt(),
                    r.getUserId().equals(me.getId()));
        }).toList();
        Average overall = averages().get(recipeId);
        Average family = familyAverages(me.getFamilyId()).get(recipeId);
        return new RecipeRatingsDto(
                overall == null ? null : overall.stars(), overall == null ? 0 : overall.count(),
                family == null ? null : family.stars(), family == null ? 0 : family.count(),
                all.stream().filter(RatingDto::mine).findFirst().orElse(null), all);
    }

    /** Sets (or changes) the user's rating of a recipe. A blank comment is kept as none. */
    @Transactional
    public void rate(Long recipeId, AppUser me, int stars, String comment) {
        requireRecipe(recipeId);
        LocalDateTime now = LocalDateTime.now(clock);
        RecipeRating r = ratings.findByRecipeIdAndUserId(recipeId, me.getId()).orElseGet(() -> {
            RecipeRating created = new RecipeRating();
            created.setRecipeId(recipeId);
            created.setUserId(me.getId());
            created.setCreatedAt(now);
            return created;
        });
        r.setStars(stars);
        r.setComment(StringUtils.hasText(comment) ? comment.trim() : null);
        r.setUpdatedAt(now);
        ratings.save(r);
    }

    @Transactional
    public void remove(Long recipeId, AppUser me) {
        ratings.findByRecipeIdAndUserId(recipeId, me.getId()).ifPresent(ratings::delete);
    }

    /** Everyone's average rating, by recipe id (recipes no one rated are left out). */
    @Transactional(readOnly = true)
    public Map<Long, Average> averages() {
        return toMap(ratings.findAverages());
    }

    /** The average rating given by a family's members, by recipe id (recipes none of them rated are left out). */
    @Transactional(readOnly = true)
    public Map<Long, Average> familyAverages(Long familyId) {
        return familyId == null ? Map.of() : toMap(ratings.findFamilyAverages(familyId));
    }

    /** One person's stars, by recipe id. */
    @Transactional(readOnly = true)
    public Map<Long, Integer> starsByUser(Long userId) {
        Map<Long, Integer> mine = new HashMap<>();
        for (Object[] row : ratings.findStarsByUser(userId)) {
            mine.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return mine;
    }

    private static Map<Long, Average> toMap(List<Object[]> rows) {
        Map<Long, Average> map = new HashMap<>();
        for (Object[] row : rows) {
            map.put((Long) row[0], new Average(((Number) row[1]).doubleValue(), ((Number) row[2]).longValue()));
        }
        return map;
    }

    private void requireRecipe(Long recipeId) {
        if (!recipes.existsById(recipeId)) {
            throw new NotFoundException("Recipe " + recipeId + " not found");
        }
    }
}
