package org.beerbower.flatinafresh.recipe;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class RecipeDtos {
    private RecipeDtos() {
    }

    public record IngredientDto(
            Long id,
            @NotBlank String name,
            BigDecimal quantity2,
            BigDecimal quantity4,
            String unit,
            String allergens,
            boolean pantry) {
    }

    public record StepDto(Long id, String title, @NotBlank String instructions) {
    }

    public record RecipeDto(
            Long id,
            @NotBlank String title,
            String subtitle,
            String description,
            String source,
            Integer prepMinutes,
            Integer totalMinutes,
            Integer calories,
            String protein,
            String tags,
            String equipment,
            String notes,
            @Valid List<IngredientDto> ingredients,
            @Valid List<StepDto> steps,
            List<Long> imageIds,
            // Who can see it: GLOBAL, FAMILY or PRIVATE. On a new recipe, the choice (left out: private, or global
            // for app admins); otherwise read-only (change it with the share endpoints).
            String visibility,
            // The rest is read-only, about the recipe and what the signed-in person may do with it
            String ownerName,
            boolean globalRequested,
            boolean canEdit,
            boolean canDelete,
            boolean canShareWithFamily,
            boolean canShareGlobally) {
        /** The recipe's content alone, for making one (as from a scan or an import). */
        public static RecipeDto content(Long id, String title, String subtitle, String description, String source,
                                        Integer prepMinutes, Integer totalMinutes, Integer calories, String protein,
                                        String tags, String equipment, String notes, List<IngredientDto> ingredients,
                                        List<StepDto> steps) {
            return new RecipeDto(id, title, subtitle, description, source, prepMinutes, totalMinutes, calories, protein,
                    tags, equipment, notes, ingredients, steps, List.of(), null, null, false, false, false, false,
                    false);
        }
    }

    /**
     * A recipe as shown in lists. Carries what the recipe browser filters and sorts on: protein, calories, time,
     * tags, ingredient names (pantry staples left out), when it was added, how often it has been planned, and its
     * star ratings: everyone's average, the family's average and the signed-in person's own (null when not rated);
     * who can see it, whether the signed-in person added it, and whether it's waiting to go global.
     */
    public record RecipeSummaryDto(
            Long id,
            String title,
            String subtitle,
            String description,
            Integer prepMinutes,
            Integer totalMinutes,
            Integer calories,
            String protein,
            String tags,
            List<String> ingredients,
            Long coverImageId,
            LocalDateTime createdAt,
            long timesPlanned,
            LocalDate lastPlanned,
            Double rating,
            long ratingCount,
            Double familyRating,
            Integer myRating,
            String visibility,
            boolean mine,
            boolean globalRequested) {
    }

    /** A recipe waiting for an app admin to approve making it global. */
    public record GlobalRequestDto(Long id, String title, String subtitle, Long coverImageId, String visibility,
                                   String ownerName, String requestedBy, LocalDateTime requestedAt) {
    }
}
