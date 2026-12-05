-- Each person can give each recipe a star rating (1-5) and an optional comment, and change it later.
-- Recipes are shared by everyone, so everyone's ratings and comments show on the recipe.
CREATE TABLE recipe_rating (
    id         BIGSERIAL PRIMARY KEY,
    recipe_id  BIGINT        NOT NULL REFERENCES recipe (id) ON DELETE CASCADE,
    user_id    BIGINT        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    stars      INTEGER       NOT NULL CHECK (stars BETWEEN 1 AND 5),
    comment    VARCHAR(2000),
    created_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_recipe_rating UNIQUE (recipe_id, user_id)
);
CREATE INDEX idx_recipe_rating_user ON recipe_rating (user_id);
