package org.beerbower.flatinafresh.rating;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** One person's star rating (1-5) and optional comment on a recipe. One per person per recipe. */
@Entity
@Table(name = "recipe_rating")
@Getter
@Setter
public class RecipeRating {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long recipeId;
    private Long userId;
    private int stars;
    private String comment;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
