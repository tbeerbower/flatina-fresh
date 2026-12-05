-- Membership rework: invite-only accounts, independent members, family admins, and recipe visibility.

-- A personal family is the hidden one-person plan of an independent member. While its owner is in a real family it
-- stays as they left it (plan, grocery products, order history), and it comes back if they leave.
ALTER TABLE family ADD COLUMN personal BOOLEAN NOT NULL DEFAULT FALSE;
-- The family admin renames the family, removes members and hands the role on. NULL only for personal families.
ALTER TABLE family ADD COLUMN admin_id BIGINT REFERENCES app_user (id) ON DELETE SET NULL;

-- The person's hidden personal family (NULL until they need one), and when they joined their current family, which
-- decides who is most senior when the family admin leaves.
ALTER TABLE app_user ADD COLUMN personal_family_id BIGINT REFERENCES family (id) ON DELETE SET NULL;
ALTER TABLE app_user ADD COLUMN family_joined_at TIMESTAMP;
UPDATE app_user SET family_joined_at = created_at;
ALTER TABLE app_user ALTER COLUMN family_joined_at SET NOT NULL;

-- Today's families: one with two or more members, or one someone has invited people to, stays a real family. A
-- family of one that never invited anybody was just its member's own plan, so it becomes their personal family.
UPDATE family SET personal = TRUE
WHERE (SELECT COUNT(*) FROM app_user u WHERE u.family_id = family.id) <= 1
  AND NOT EXISTS (SELECT 1 FROM family_invite i WHERE i.family_id = family.id);
UPDATE app_user SET personal_family_id = family_id
WHERE family_id IN (SELECT f.id FROM family f WHERE f.personal = TRUE);

-- Each real family's admin is its creator if they are still in it, else its most senior member.
UPDATE family SET admin_id = COALESCE(
        (SELECT u.id FROM app_user u WHERE u.id = family.created_by AND u.family_id = family.id),
        (SELECT u.id FROM app_user u WHERE u.family_id = family.id ORDER BY u.created_at, u.id LIMIT 1))
WHERE personal = FALSE;

-- Recipes are GLOBAL (everyone), FAMILY (one family's members) or PRIVATE (only the person who added it). Every
-- recipe so far is global. Asking for a recipe to go global marks it until an app admin approves or declines.
ALTER TABLE recipe ADD COLUMN visibility VARCHAR(10) NOT NULL DEFAULT 'GLOBAL';
ALTER TABLE recipe ADD COLUMN owner_id BIGINT REFERENCES app_user (id) ON DELETE SET NULL;
ALTER TABLE recipe ADD COLUMN family_id BIGINT REFERENCES family (id) ON DELETE SET NULL;
ALTER TABLE recipe ADD COLUMN global_requested_at TIMESTAMP;
ALTER TABLE recipe ADD COLUMN global_requested_by BIGINT REFERENCES app_user (id) ON DELETE SET NULL;
CREATE INDEX idx_recipe_family ON recipe (family_id);
CREATE INDEX idx_recipe_owner ON recipe (owner_id);

-- Invites now go to an email address, and are either to join a family (FAMILY) or to make an account with no family
-- (INDEPENDENT, family_id NULL).
ALTER TABLE family_invite ALTER COLUMN family_id DROP NOT NULL;
ALTER TABLE family_invite ADD COLUMN kind VARCHAR(12) NOT NULL DEFAULT 'FAMILY';
ALTER TABLE family_invite ADD COLUMN email VARCHAR(254);
CREATE INDEX idx_family_invite_email ON family_invite (email);
CREATE INDEX idx_family_invite_created_by ON family_invite (created_by);

-- App-wide settings an app admin can change, e.g. open_signup (anyone may make an account from the sign-in page).
CREATE TABLE app_setting (
    setting_key   VARCHAR(100) PRIMARY KEY,
    setting_value VARCHAR(1000)
);
