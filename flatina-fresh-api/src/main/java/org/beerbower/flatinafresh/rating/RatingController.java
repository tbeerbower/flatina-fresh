package org.beerbower.flatinafresh.rating;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.rating.RatingService.RecipeRatingsDto;
import org.beerbower.flatinafresh.recipe.RecipeService;
import org.beerbower.flatinafresh.user.AppUser;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * A recipe's star ratings and comments. Each person has one rating per recipe, which they can change or remove. Only
 * people who can see the recipe can see or add its ratings.
 */
@RestController
@RequestMapping("/api/recipes/{recipeId}/ratings")
@RequiredArgsConstructor
public class RatingController {
    private final RatingService service;
    private final FamilyService familyService;
    private final RecipeService recipes;

    public record RateRequest(@NotNull @Min(1) @Max(5) Integer stars, @Size(max = 2000) String comment) {
    }

    @GetMapping
    public RecipeRatingsDto list(@PathVariable Long recipeId, Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        recipes.requireVisible(recipeId, me);
        return service.forRecipe(recipeId, me);
    }

    /** Sets or changes the signed-in person's rating; returns the recipe's ratings as they now stand. */
    @PutMapping("/mine")
    public RecipeRatingsDto rate(@PathVariable Long recipeId, @Valid @RequestBody RateRequest request,
                                 Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        recipes.requireVisible(recipeId, me);
        service.rate(recipeId, me, request.stars(), request.comment());
        return service.forRecipe(recipeId, me);
    }

    @DeleteMapping("/mine")
    public RecipeRatingsDto remove(@PathVariable Long recipeId, Authentication authentication) {
        AppUser me = familyService.currentUser(authentication);
        service.remove(recipeId, me);
        return service.forRecipe(recipeId, me);
    }
}
