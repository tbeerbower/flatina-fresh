package org.beerbower.flatinafresh.recipe;

import java.util.Set;

/**
 * Who is looking at recipes, for deciding what they may see and change: their id, the family whose plan they see
 * ({@code inFamily} false when that is their own personal plan), whether they run that family, whether they are an app
 * admin, and the recipes on their family's plan (which they may open even if they couldn't otherwise see them, say
 * another member's private recipe that member put on the plan).
 */
public record Viewer(Long userId, Long familyId, boolean inFamily, boolean familyAdmin, boolean appAdmin,
                     Set<Long> planned) {

    /** Whether the recipe shows in their recipe lists and picker. */
    public boolean lists(Recipe r) {
        return switch (r.getVisibility()) {
            case Recipe.GLOBAL -> true;
            case Recipe.FAMILY -> inFamily && r.getFamilyId() != null && r.getFamilyId().equals(familyId);
            default -> userId.equals(r.getOwnerId());
        };
    }

    /** Whether they may open it: listed, on their plan, or (app admins) waiting for approval to go global. */
    public boolean sees(Recipe r) {
        return lists(r) || planned.contains(r.getId()) || (appAdmin && r.getGlobalRequestedAt() != null);
    }

    /** Global recipes: app admins. Family recipes: the family's members. Private ones: their owner. */
    public boolean canEdit(Recipe r) {
        return switch (r.getVisibility()) {
            case Recipe.GLOBAL -> appAdmin;
            case Recipe.FAMILY -> lists(r) || (appAdmin && r.getGlobalRequestedAt() != null);
            default -> userId.equals(r.getOwnerId()) || (appAdmin && r.getGlobalRequestedAt() != null);
        };
    }

    /** Global recipes: app admins. Family recipes: whoever added it, or the family admin. Private ones: their owner. */
    public boolean canDelete(Recipe r) {
        return switch (r.getVisibility()) {
            case Recipe.GLOBAL -> appAdmin;
            case Recipe.FAMILY -> lists(r) && (familyAdmin || userId.equals(r.getOwnerId()));
            default -> userId.equals(r.getOwnerId());
        };
    }

    /** Sharing a private recipe of theirs with the family they're in. */
    public boolean canShareWithFamily(Recipe r) {
        return Recipe.PRIVATE.equals(r.getVisibility()) && inFamily && userId.equals(r.getOwnerId());
    }

    /**
     * Making it global: app admins may do it straight away to any recipe they see; others ask for it, for a private
     * recipe of theirs or one of their family's.
     */
    public boolean canShareGlobally(Recipe r) {
        if (Recipe.GLOBAL.equals(r.getVisibility())) {
            return false;
        }
        if (appAdmin) {
            return sees(r);
        }
        return r.getGlobalRequestedAt() == null && lists(r);
    }
}
