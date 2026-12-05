package org.beerbower.flatinafresh.recipe;

import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.family.Family;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.rating.RatingService;
import org.beerbower.flatinafresh.rating.RatingService.Average;
import org.beerbower.flatinafresh.recipe.RecipeDtos.GlobalRequestDto;
import org.beerbower.flatinafresh.recipe.RecipeDtos.IngredientDto;
import org.beerbower.flatinafresh.recipe.RecipeDtos.RecipeDto;
import org.beerbower.flatinafresh.recipe.RecipeDtos.RecipeSummaryDto;
import org.beerbower.flatinafresh.recipe.RecipeDtos.StepDto;
import org.beerbower.flatinafresh.user.AppUser;
import org.beerbower.flatinafresh.user.AppUserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RecipeService {
    private final RecipeRepository recipes;
    private final RecipeImageRepository images;
    private final RatingService ratings;
    private final FamilyService familyService;
    private final AppUserRepository users;
    private final Clock clock;

    /** What {@code me} may see and do with recipes. */
    @Transactional(readOnly = true)
    public Viewer viewer(AppUser me) {
        Family family = familyService.realFamily(me);
        return new Viewer(me.getId(), me.getFamilyId(), family != null,
                family != null && me.getId().equals(family.getAdminId()), me.isAdmin(),
                new HashSet<>(recipes.findPlannedRecipeIds(me.getFamilyId())));
    }

    /**
     * The recipes {@code me} can see: global ones, their family's, and their own private ones. How often and when they
     * were last planned is per family.
     */
    @Transactional(readOnly = true)
    public List<RecipeSummaryDto> list(String query, AppUser me) {
        Viewer viewer = viewer(me);
        Long familyId = me.getFamilyId();
        Long userId = me.getId();
        String q = StringUtils.hasText(query) ? query.trim() : null;
        List<Recipe> found = (q == null ? recipes.findAllOrderByTitle() : recipes.search(q)).stream()
                .filter(viewer::lists).toList();

        // Load covers, ingredient names and plan stats in three queries rather than three per recipe
        Map<Long, Long> covers = coverImageIds();
        Map<Long, List<String>> ingredientNames = new HashMap<>();
        for (Object[] row : recipes.findIngredientNames()) {
            ingredientNames.computeIfAbsent((Long) row[0], k -> new ArrayList<>()).add((String) row[1]);
        }
        Map<Long, Object[]> planStats = new HashMap<>();
        for (Object[] row : recipes.findPlanStats(familyId)) {
            planStats.put((Long) row[0], row);
        }

        Map<Long, Average> overall = ratings.averages();
        Map<Long, Average> family = ratings.familyAverages(familyId);
        Map<Long, Integer> mine = ratings.starsByUser(userId);

        return found.stream().map(r -> {
            Object[] stats = planStats.get(r.getId());
            Average all = overall.get(r.getId());
            Average ours = family.get(r.getId());
            return new RecipeSummaryDto(r.getId(), r.getTitle(), r.getSubtitle(), r.getDescription(),
                    r.getPrepMinutes(), r.getTotalMinutes(), r.getCalories(), r.getProtein(), r.getTags(),
                    ingredientNames.getOrDefault(r.getId(), List.of()), covers.get(r.getId()), r.getCreatedAt(),
                    stats == null ? 0 : ((Number) stats[1]).longValue(),
                    stats == null ? null : (LocalDate) stats[2],
                    all == null ? null : all.stars(), all == null ? 0 : all.count(),
                    ours == null ? null : ours.stars(), mine.get(r.getId()), r.getVisibility(),
                    userId.equals(r.getOwnerId()), r.getGlobalRequestedAt() != null);
        }).toList();
    }

    /** Cover (first) image id of every recipe that has images, by recipe id. */
    @Transactional(readOnly = true)
    public Map<Long, Long> coverImageIds() {
        Map<Long, Long> covers = new HashMap<>();
        for (Object[] row : images.findAllIdsInOrder()) {
            covers.putIfAbsent((Long) row[0], (Long) row[1]);
        }
        return covers;
    }

    @Transactional(readOnly = true)
    public RecipeDto get(Long id, AppUser me) {
        Viewer viewer = viewer(me);
        return toDto(visible(id, viewer), viewer);
    }

    /** The recipe, if {@code me} may open it; else not found (whether or not it exists). */
    @Transactional(readOnly = true)
    public Recipe requireVisible(Long id, AppUser me) {
        return visible(id, viewer(me));
    }

    private Recipe visible(Long id, Viewer viewer) {
        Recipe recipe = find(id);
        if (!viewer.sees(recipe)) {
            throw new NotFoundException("Recipe " + id + " not found");
        }
        return recipe;
    }

    /** A global recipe, as from an app admin's import. */
    @Transactional
    public RecipeDto createGlobal(RecipeDto dto, AppUser by) {
        Recipe recipe = new Recipe();
        apply(recipe, dto);
        recipe.setVisibility(Recipe.GLOBAL);
        recipe.setOwnerId(by == null ? null : by.getId());
        return toDto(recipes.save(recipe), null);
    }

    /**
     * A new recipe from {@code me}. Its visibility is the one asked for: PRIVATE (the default; GLOBAL for app admins),
     * FAMILY (their family must be a real one), or GLOBAL, which for anyone but an app admin makes it private and asks
     * an app admin to approve it.
     */
    @Transactional
    public RecipeDto create(RecipeDto dto, AppUser me) {
        Viewer viewer = viewer(me);
        String wanted = dto.visibility() == null ? (me.isAdmin() ? Recipe.GLOBAL : Recipe.PRIVATE)
                : dto.visibility().trim().toUpperCase(java.util.Locale.ROOT);
        Recipe recipe = new Recipe();
        apply(recipe, dto);
        recipe.setOwnerId(me.getId());
        switch (wanted) {
            case Recipe.GLOBAL -> {
                if (me.isAdmin()) {
                    recipe.setVisibility(Recipe.GLOBAL);
                } else {
                    recipe.setVisibility(Recipe.PRIVATE);
                    requestGlobal(recipe, me);
                }
            }
            case Recipe.FAMILY -> {
                if (!viewer.inFamily()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You aren't in a family");
                }
                recipe.setVisibility(Recipe.FAMILY);
                recipe.setFamilyId(me.getFamilyId());
            }
            case Recipe.PRIVATE -> recipe.setVisibility(Recipe.PRIVATE);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Visibility must be GLOBAL, FAMILY or PRIVATE");
        }
        return toDto(recipes.save(recipe), viewer);
    }

    @Transactional
    public RecipeDto update(Long id, RecipeDto dto, AppUser me) {
        Viewer viewer = viewer(me);
        Recipe recipe = editable(id, viewer);
        apply(recipe, dto);
        return toDto(recipes.save(recipe), viewer);
    }

    @Transactional
    public void delete(Long id, AppUser me) {
        Viewer viewer = viewer(me);
        Recipe recipe = visible(id, viewer);
        if (!viewer.canDelete(recipe)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, switch (recipe.getVisibility()) {
                case Recipe.GLOBAL -> "Only an app admin can delete a recipe everyone sees";
                case Recipe.FAMILY -> "Only whoever added it or the family admin can delete a family recipe";
                default -> "Only whoever added it can delete it";
            });
        }
        recipes.delete(recipe);
    }

    /** The recipe, if {@code viewer} may change it (its content or images). */
    private Recipe editable(Long id, Viewer viewer) {
        Recipe recipe = visible(id, viewer);
        if (!viewer.canEdit(recipe)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, Recipe.GLOBAL.equals(recipe.getVisibility())
                    ? "Only an app admin can change a recipe everyone sees" : "You can't change this recipe");
        }
        return recipe;
    }

    /** Checks that {@code me} may change the recipe's images. */
    @Transactional(readOnly = true)
    public void requireEditable(Long id, AppUser me) {
        editable(id, viewer(me));
    }

    /**
     * Shares a recipe more widely: {@code FAMILY} puts a private recipe of yours in your family's recipes; {@code
     * GLOBAL} makes it everyone's straight away for an app admin, and otherwise asks an app admin to approve it.
     * Recipes are never made less visible here.
     */
    @Transactional
    public RecipeDto share(Long id, String to, AppUser me) {
        Viewer viewer = viewer(me);
        Recipe recipe = visible(id, viewer);
        String target = to == null ? "" : to.trim().toUpperCase(java.util.Locale.ROOT);
        if (Recipe.FAMILY.equals(target)) {
            if (!viewer.canShareWithFamily(recipe)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        viewer.inFamily() ? "Only a private recipe you added can be shared with your family"
                                : "You aren't in a family");
            }
            recipe.setVisibility(Recipe.FAMILY);
            recipe.setFamilyId(me.getFamilyId());
        } else if (Recipe.GLOBAL.equals(target)) {
            if (!viewer.canShareGlobally(recipe)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, recipe.getGlobalRequestedAt() != null
                        ? "It's already waiting for an app admin" : "You can't share this recipe with everyone");
            }
            if (me.isAdmin()) {
                makeGlobal(recipe);
            } else {
                requestGlobal(recipe, me);
            }
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Share with FAMILY or GLOBAL");
        }
        return toDto(recipes.save(recipe), viewer);
    }

    /** Withdraws a request to make a recipe global: whoever asked, or anyone who can edit it, may. */
    @Transactional
    public RecipeDto withdrawGlobalRequest(Long id, AppUser me) {
        Viewer viewer = viewer(me);
        Recipe recipe = visible(id, viewer);
        if (recipe.getGlobalRequestedAt() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "It isn't waiting to go global");
        }
        if (!me.getId().equals(recipe.getGlobalRequestedBy()) && !viewer.canEdit(recipe)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can't change this recipe");
        }
        clearRequest(recipe);
        return toDto(recipe, viewer);
    }

    /** App admin: recipes waiting to go global, oldest request first. */
    @Transactional(readOnly = true)
    public List<GlobalRequestDto> globalRequests() {
        Map<Long, Long> covers = coverImageIds();
        return recipes.findByGlobalRequestedAtIsNotNullOrderByGlobalRequestedAt().stream()
                .map(r -> new GlobalRequestDto(r.getId(), r.getTitle(), r.getSubtitle(), covers.get(r.getId()),
                        r.getVisibility(), userName(r.getOwnerId()), userName(r.getGlobalRequestedBy()),
                        r.getGlobalRequestedAt()))
                .toList();
    }

    /** App admin: approve a request, making the recipe global (from then on only app admins change it). */
    @Transactional
    public void approveGlobal(Long id) {
        Recipe recipe = find(id);
        if (recipe.getGlobalRequestedAt() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "It isn't waiting to go global");
        }
        makeGlobal(recipe);
    }

    /** App admin: decline a request; the recipe stays as it was. */
    @Transactional
    public void declineGlobal(Long id) {
        clearRequest(find(id));
    }

    private void requestGlobal(Recipe recipe, AppUser me) {
        recipe.setGlobalRequestedAt(LocalDateTime.now(clock));
        recipe.setGlobalRequestedBy(me.getId());
    }

    private static void clearRequest(Recipe recipe) {
        recipe.setGlobalRequestedAt(null);
        recipe.setGlobalRequestedBy(null);
    }

    private static void makeGlobal(Recipe recipe) {
        recipe.setVisibility(Recipe.GLOBAL);
        recipe.setFamilyId(null);
        clearRequest(recipe);
    }

    private String userName(Long id) {
        return id == null ? null : users.findById(id).map(AppUser::name).orElse(null);
    }

    @Transactional
    public void addImage(Long recipeId, int position, String contentType, byte[] data) {
        RecipeImage image = new RecipeImage();
        image.setRecipeId(recipeId);
        image.setPosition(position);
        image.setContentType(contentType);
        image.setData(data);
        images.save(image);
    }

    /** Appends an image after the recipe's existing ones. */
    @Transactional
    public Long appendImage(Long recipeId, String contentType, byte[] data) {
        find(recipeId);
        RecipeImage image = new RecipeImage();
        image.setRecipeId(recipeId);
        image.setPosition(images.findMaxPosition(recipeId) + 1);
        image.setContentType(contentType);
        image.setData(data);
        return images.save(image).getId();
    }

    @Transactional
    public void deleteImage(Long recipeId, Long imageId) {
        images.delete(images.findByIdAndRecipeId(imageId, recipeId)
                .orElseThrow(() -> new NotFoundException("Image not found")));
    }

    /** Whether a global recipe already has this title (imports skip those). */
    @Transactional(readOnly = true)
    public boolean existsByTitle(String title) {
        return recipes.existsByTitleIgnoreCaseAndVisibility(title.trim(), Recipe.GLOBAL);
    }

    @Transactional(readOnly = true)
    public RecipeImage getImage(Long recipeId, Long imageId, AppUser me) {
        requireVisible(recipeId, me);
        RecipeImage image = images.findByIdAndRecipeId(imageId, recipeId)
                .orElseThrow(() -> new NotFoundException("Image not found"));
        image.getData(); // load lazy column inside the transaction
        return image;
    }

    Recipe find(Long id) {
        return recipes.findById(id).orElseThrow(() -> new NotFoundException("Recipe " + id + " not found"));
    }

    private void apply(Recipe recipe, RecipeDto dto) {
        recipe.setTitle(dto.title().trim());
        recipe.setSubtitle(dto.subtitle());
        recipe.setDescription(dto.description());
        recipe.setSource(dto.source());
        recipe.setPrepMinutes(dto.prepMinutes());
        recipe.setTotalMinutes(dto.totalMinutes());
        recipe.setCalories(dto.calories());
        recipe.setTags(dto.tags());
        recipe.setEquipment(dto.equipment());
        recipe.setNotes(dto.notes());

        recipe.getIngredients().clear();
        List<IngredientDto> ingredients = dto.ingredients() == null ? List.of() : dto.ingredients();
        for (int i = 0; i < ingredients.size(); i++) {
            IngredientDto in = ingredients.get(i);
            RecipeIngredient ing = new RecipeIngredient();
            ing.setRecipe(recipe);
            ing.setPosition(i);
            ing.setName(in.name().trim());
            ing.setQuantity2(in.quantity2());
            ing.setQuantity4(in.quantity4());
            ing.setUnit(StringUtils.hasText(in.unit()) ? in.unit().trim() : null);
            ing.setAllergens(in.allergens());
            ing.setPantry(in.pantry());
            recipe.getIngredients().add(ing);
        }

        String protein = Proteins.normalize(dto.protein());
        recipe.setProtein(protein != null ? protein
                : Proteins.classify(dto.tags(), recipe.getIngredients().stream().map(RecipeIngredient::getName).toList()));

        recipe.getSteps().clear();
        List<StepDto> steps = dto.steps() == null ? List.of() : dto.steps();
        for (int i = 0; i < steps.size(); i++) {
            StepDto s = steps.get(i);
            RecipeStep step = new RecipeStep();
            step.setRecipe(recipe);
            step.setPosition(i);
            step.setTitle(s.title());
            step.setInstructions(s.instructions());
            recipe.getSteps().add(step);
        }
    }

    private RecipeDto toDto(Recipe r, Viewer v) {
        List<IngredientDto> ingredients = r.getIngredients().stream()
                .map(i -> new IngredientDto(i.getId(), i.getName(), i.getQuantity2(), i.getQuantity4(), i.getUnit(),
                        i.getAllergens(), i.isPantry()))
                .toList();
        List<StepDto> steps = r.getSteps().stream()
                .map(s -> new StepDto(s.getId(), s.getTitle(), s.getInstructions()))
                .toList();
        List<Long> imageIds = r.getId() == null ? List.of() : images.findIdsByRecipeId(r.getId());
        return new RecipeDto(r.getId(), r.getTitle(), r.getSubtitle(), r.getDescription(), r.getSource(),
                r.getPrepMinutes(), r.getTotalMinutes(), r.getCalories(), r.getProtein(), r.getTags(), r.getEquipment(), r.getNotes(),
                ingredients, steps, imageIds, r.getVisibility(), userName(r.getOwnerId()),
                r.getGlobalRequestedAt() != null, v != null && v.canEdit(r), v != null && v.canDelete(r),
                v != null && v.canShareWithFamily(r), v != null && v.canShareGlobally(r));
    }
}
