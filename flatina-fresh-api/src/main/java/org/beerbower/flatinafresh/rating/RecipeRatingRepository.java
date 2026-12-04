package org.beerbower.flatinafresh.rating;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface RecipeRatingRepository extends JpaRepository<RecipeRating, Long> {
    Optional<RecipeRating> findByRecipeIdAndUserId(Long recipeId, Long userId);

    /** A recipe's ratings with who gave them: [rating, the rater's name, display name], newest first. */
    @Query("""
            select r, u.username, u.displayName from RecipeRating r, AppUser u
            where u.id = r.userId and r.recipeId = ?1
            order by r.updatedAt desc
            """)
    List<Object[]> findWithNames(Long recipeId);

    /** [recipeId, average stars, number of ratings] over everyone's ratings. */
    @Query("select r.recipeId, avg(r.stars), count(r) from RecipeRating r group by r.recipeId")
    List<Object[]> findAverages();

    /** [recipeId, average stars, number of ratings] over the ratings of one family's members. */
    @Query("""
            select r.recipeId, avg(r.stars), count(r) from RecipeRating r, AppUser u
            where u.id = r.userId and u.familyId = ?1
            group by r.recipeId
            """)
    List<Object[]> findFamilyAverages(Long familyId);

    /** [recipeId, stars] of one person's ratings. */
    @Query("select r.recipeId, r.stars from RecipeRating r where r.userId = ?1")
    List<Object[]> findStarsByUser(Long userId);
}
