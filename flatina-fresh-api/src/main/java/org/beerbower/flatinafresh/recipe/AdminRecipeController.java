package org.beerbower.flatinafresh.recipe;

import lombok.RequiredArgsConstructor;
import org.beerbower.flatinafresh.recipe.RecipeDtos.GlobalRequestDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** App admin: approve or decline requests to make recipes global. */
@RestController
@RequestMapping("/api/admin/recipes/requests")
@RequiredArgsConstructor
public class AdminRecipeController {
    private final RecipeService service;

    @GetMapping
    public List<GlobalRequestDto> list() {
        return service.globalRequests();
    }

    @PostMapping("/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@PathVariable Long id) {
        service.approveGlobal(id);
    }

    @PostMapping("/{id}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(@PathVariable Long id) {
        service.declineGlobal(id);
    }
}
