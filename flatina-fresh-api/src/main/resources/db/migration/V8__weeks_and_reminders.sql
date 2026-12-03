-- What a family did about each week beyond its meals: the grocery order, skipping it, and the automatic meal pick.
CREATE TABLE plan_week (
    id                   BIGSERIAL PRIMARY KEY,
    family_id            BIGINT    NOT NULL REFERENCES family (id) ON DELETE CASCADE,
    week_start           DATE      NOT NULL, -- a Monday
    -- Skipped weeks get no automatic meals and no order reminders (meals already picked stay)
    skipped              BOOLEAN   NOT NULL DEFAULT FALSE,
    -- Set when someone marks the week's grocery order as placed; the order_* details are all optional
    ordered_at           TIMESTAMP,
    ordered_by           BIGINT REFERENCES app_user (id) ON DELETE SET NULL,
    order_store          VARCHAR(200),
    order_number         VARCHAR(200),
    order_total          NUMERIC(10, 2),
    order_expected       DATE,
    order_notes          VARCHAR(1000),
    -- When the automatic pick looked at this week. It looks once, so clearing auto-picked meals never re-picks.
    auto_pick_checked_at TIMESTAMP,
    auto_picked          BOOLEAN   NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_plan_week UNIQUE (family_id, week_start)
);

-- Email reminders to place the grocery order, on the days each person chooses
ALTER TABLE app_user ADD COLUMN reminder_days VARCHAR(100); -- e.g. FRIDAY,SATURDAY,SUNDAY; NULL = off
ALTER TABLE app_user ADD COLUMN reminder_hour INTEGER NOT NULL DEFAULT 9;
ALTER TABLE app_user ADD COLUMN time_zone VARCHAR(64);
ALTER TABLE app_user ADD COLUMN last_reminder_on DATE;
