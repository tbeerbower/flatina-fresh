package org.beerbower.flatinafresh.recipe;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.family.FamilyService;
import org.beerbower.flatinafresh.recipe.RecipeDtos.RecipeDto;
import org.beerbower.flatinafresh.recipe.RecipeDtos.RecipeSummaryDto;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/recipes")
@RequiredArgsConstructor
public class RecipeController {
    private final RecipeService service;
    private final FamilyService familyService;

    /** The recipes you can see: global ones, your family's, and your own private ones. */
    @GetMapping
    public List<RecipeSummaryDto> list(@RequestParam(required = false) String q, Authentication authentication) {
        return service.list(q, familyService.currentUser(authentication));
    }

    @GetMapping("/{id}")
    public RecipeDto get(@PathVariable Long id, Authentication authentication) {
        return service.get(id, familyService.currentUser(authentication));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecipeDto create(@Valid @RequestBody RecipeDto dto, Authentication authentication) {
        return service.create(dto, familyService.currentUser(authentication));
    }

    @PutMapping("/{id}")
    public RecipeDto update(@PathVariable Long id, @Valid @RequestBody RecipeDto dto, Authentication authentication) {
        return service.update(id, dto, familyService.currentUser(authentication));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Authentication authentication) {
        service.delete(id, familyService.currentUser(authentication));
    }

    /** {@code to}: FAMILY (share a private recipe with your family) or GLOBAL (everyone; needs app admin approval). */
    public record ShareRequest(@NotBlank String to) {
    }

    @PostMapping("/{id}/share")
    public RecipeDto share(@PathVariable Long id, @Valid @RequestBody ShareRequest request,
                           Authentication authentication) {
        return service.share(id, request.to(), familyService.currentUser(authentication));
    }

    /** Withdraw a request to make the recipe global. */
    @DeleteMapping("/{id}/share")
    public RecipeDto withdrawShare(@PathVariable Long id, Authentication authentication) {
        return service.withdrawGlobalRequest(id, familyService.currentUser(authentication));
    }

    @GetMapping("/{id}/images/{imageId}")
    public ResponseEntity<byte[]> image(@PathVariable Long id, @PathVariable Long imageId,
                                        Authentication authentication) {
        RecipeImage image = service.getImage(id, imageId, familyService.currentUser(authentication));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.getContentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate())
                .body(image.getData());
    }
}
