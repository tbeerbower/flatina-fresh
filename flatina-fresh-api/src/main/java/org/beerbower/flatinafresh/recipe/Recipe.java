package org.beerbower.flatinafresh.recipe;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "recipe")
@Getter
@Setter
public class Recipe {
    public static final String GLOBAL = "GLOBAL";
    public static final String FAMILY = "FAMILY";
    public static final String PRIVATE = "PRIVATE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;
    private String subtitle;
    private String description;
    private String source;
    private Integer prepMinutes;
    private Integer totalMinutes;
    private Integer calories;
    private String protein;
    private String tags;
    private String equipment;
    private String notes;
    /** {@link #GLOBAL}, {@link #FAMILY} (only {@link #familyId}'s members) or {@link #PRIVATE} (only the owner). */
    private String visibility = PRIVATE;
    /** Who added it; null for recipes from before owners were kept, or whose owner's account is gone. */
    private Long ownerId;
    /** The family a FAMILY recipe belongs to. */
    private Long familyId;
    /** Set while someone asks for the recipe to go global, until an app admin approves or declines. */
    private LocalDateTime globalRequestedAt;
    private Long globalRequestedBy;
    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime updatedAt = LocalDateTime.now();

    @OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<RecipeIngredient> ingredients = new ArrayList<>();

    @OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<RecipeStep> steps = new ArrayList<>();

    @PreUpdate
    void touch() {
        updatedAt = LocalDateTime.now();
    }
}
