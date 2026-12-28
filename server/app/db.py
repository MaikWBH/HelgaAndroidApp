import os
import time
from contextlib import asynccontextmanager
import aiosqlite

from . import settings

DB_PATH = settings.DB_PATH


def now_ms() -> int:
    return int(time.time() * 1000)


# Alle sync-fähigen Tabellen in Reihenfolge (Fremdschlüssel-Abhängigkeiten beachten)
# foods/units/product_units/app_settings: keine Kotlin-Entity/DAO im Client – nur
# Server-Altlast, daher nicht (mehr) Teil des Sync-Umfangs (spart Payload+Zeit).
# Die drei früheren Tabellen für Zutat-Produkt-Zuordnung, Preise und Einkäufe werden seit
# Phase 3a nicht mehr angelegt (kein Leser/Schreiber); vorhandene Tabellen bleiben unangetastet.
SYNC_TABLES = [
    "recipes",
    "recipe_ingredients",
    "recipe_instructions",
    "recipe_tags",
    "recipe_categories",
    "stores",
    "store_aisles",
    "aisle_products",
    "shopping_lists",
    "shopping_items",
    "shopping_list_staples",
    "weekplan_days",
    "weekplan_recipes",
    "weekplan_extras",
    "recipe_history",
    "recipe_feedback",
    "quick_emojis",
    "weekplan_settings",
    "weekplan_constraints",
    "off_products",
    "monthly_budgets",
    "weekplan_day_markers",
    "weekplan_day_marker_assignments",
]

# Bon-Tabellen: eigenes bon-weises Protokoll (/api/receipts, Phase 3a) statt Voll-Sync. Alte App-Versionen
# dürfen sie weiterhin über POST /api/sync einliefern (sync.LEGACY_PUSH_TABLES), erhalten sie aber nicht mehr zurück.
RECEIPT_TABLES = ["receipts", "receipt_items"]

SCHEMA = """
PRAGMA journal_mode=WAL;
PRAGMA foreign_keys=ON;

CREATE TABLE IF NOT EXISTS recipes (
    id          TEXT PRIMARY KEY,
    slug        TEXT NOT NULL DEFAULT '',
    name        TEXT NOT NULL DEFAULT '',
    description TEXT DEFAULT '',
    recipe_yield TEXT DEFAULT '',
    prep_time   TEXT DEFAULT '',
    cook_time   TEXT DEFAULT '',
    total_time  TEXT DEFAULT '',
    image_path  TEXT DEFAULT '',
    source_url  TEXT DEFAULT '',
    rating      INTEGER DEFAULT 0,
    protein_type TEXT DEFAULT '',
    effort      TEXT DEFAULT '',
    cuisine     TEXT DEFAULT '',
    meal_type   TEXT DEFAULT '',
    meal_slot   TEXT NOT NULL DEFAULT 'other',
    season_fit  TEXT DEFAULT '',
    nutrition_kcal        REAL NOT NULL DEFAULT 0.0,
    nutrition_protein     REAL NOT NULL DEFAULT 0.0,
    nutrition_fat         REAL NOT NULL DEFAULT 0.0,
    nutrition_carbs       REAL NOT NULL DEFAULT 0.0,
    nutrition_nutri_score TEXT NOT NULL DEFAULT '',
    nutrition_source      TEXT NOT NULL DEFAULT '',
    last_servings INTEGER NOT NULL DEFAULT 0,
    is_favorite INTEGER NOT NULL DEFAULT 0,
    personal_notes TEXT NOT NULL DEFAULT '',
    created_at  INTEGER NOT NULL DEFAULT 0,
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS recipe_ingredients (
    id          TEXT PRIMARY KEY,
    recipe_id   TEXT NOT NULL,
    position    INTEGER DEFAULT 0,
    quantity    REAL DEFAULT 0,
    unit        TEXT DEFAULT '',
    food        TEXT DEFAULT '',
    note        TEXT DEFAULT '',
    off_barcode TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS recipe_instructions (
    id          TEXT PRIMARY KEY,
    recipe_id   TEXT NOT NULL,
    position    INTEGER DEFAULT 0,
    text        TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS recipe_tags (
    id          TEXT PRIMARY KEY,
    recipe_id   TEXT NOT NULL,
    name        TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS recipe_categories (
    id          TEXT PRIMARY KEY,
    recipe_id   TEXT NOT NULL,
    name        TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS foods (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS units (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS product_units (
    id           TEXT PRIMARY KEY,
    product_name TEXT NOT NULL DEFAULT '',
    unit_name    TEXT NOT NULL DEFAULT '',
    sort_order   INTEGER DEFAULT 0,
    updated_at   INTEGER NOT NULL DEFAULT 0,
    deleted      INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS stores (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL DEFAULT '',
    is_active   INTEGER DEFAULT 0,
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS store_aisles (
    id          TEXT PRIMARY KEY,
    store_id    TEXT NOT NULL,
    aisle_name  TEXT NOT NULL DEFAULT '',
    sort_order  INTEGER DEFAULT 0,
    category_key TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS aisle_products (
    id           TEXT PRIMARY KEY,
    aisle_name   TEXT NOT NULL DEFAULT '',
    product_name TEXT NOT NULL DEFAULT '',
    store_id     TEXT DEFAULT '',
    updated_at   INTEGER NOT NULL DEFAULT 0,
    deleted      INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS shopping_lists (
    id                   TEXT PRIMARY KEY,
    name                 TEXT NOT NULL DEFAULT '',
    is_active            INTEGER DEFAULT 0,
    is_default_weekplan  INTEGER DEFAULT 0,
    is_default_recipe    INTEGER DEFAULT 0,
    updated_at           INTEGER NOT NULL DEFAULT 0,
    deleted              INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS shopping_items (
    id                  TEXT PRIMARY KEY,
    list_id             TEXT NOT NULL,
    name                TEXT NOT NULL DEFAULT '',
    quantity            REAL DEFAULT 1,
    unit                TEXT DEFAULT '',
    aisle               TEXT DEFAULT '',
    source              TEXT DEFAULT 'manual',
    is_checked          INTEGER DEFAULT 0,
    sort_order          INTEGER DEFAULT 0,
    origins             TEXT NOT NULL DEFAULT '[]',
    off_barcode         TEXT NOT NULL DEFAULT '',
    off_product_id      TEXT NOT NULL DEFAULT '',
    price_estimate      REAL NOT NULL DEFAULT 0.0,
    price_last_checked  INTEGER NOT NULL DEFAULT 0,
    updated_at          INTEGER NOT NULL DEFAULT 0,
    deleted             INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS shopping_list_staples (
    id          TEXT PRIMARY KEY,
    list_id     TEXT NOT NULL,
    name        TEXT NOT NULL DEFAULT '',
    quantity    REAL DEFAULT 1,
    sort_order  INTEGER DEFAULT 0,
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS weekplan_days (
    id            TEXT PRIMARY KEY,
    plan_date     TEXT NOT NULL DEFAULT '',
    note          TEXT DEFAULT '',
    is_quick_day  INTEGER NOT NULL DEFAULT 0,
    is_guest_day  INTEGER NOT NULL DEFAULT 0,
    is_skipped    INTEGER NOT NULL DEFAULT 0,
    is_locked     INTEGER NOT NULL DEFAULT 0,
    appended_to_week TEXT NOT NULL DEFAULT '',
    updated_at    INTEGER NOT NULL DEFAULT 0,
    deleted       INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS weekplan_recipes (
    id              TEXT PRIMARY KEY,
    weekplan_day_id TEXT NOT NULL,
    recipe_id       TEXT NOT NULL,
    position        INTEGER DEFAULT 0,
    meal_slot       TEXT NOT NULL DEFAULT '',
    is_locked       INTEGER NOT NULL DEFAULT 0,
    updated_at      INTEGER NOT NULL DEFAULT 0,
    deleted         INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS weekplan_extras (
    id              TEXT PRIMARY KEY,
    weekplan_day_id TEXT NOT NULL,
    item_text       TEXT NOT NULL DEFAULT '',
    position        INTEGER DEFAULT 0,
    updated_at      INTEGER NOT NULL DEFAULT 0,
    deleted         INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS recipe_history (
    id           TEXT PRIMARY KEY,
    recipe_id    TEXT NOT NULL,
    planned_date TEXT NOT NULL DEFAULT '',
    cooked       INTEGER NOT NULL DEFAULT 0,
    updated_at   INTEGER NOT NULL DEFAULT 0,
    deleted      INTEGER NOT NULL DEFAULT 0
);

-- "Gefällt mir"-Feedback je Rezept+geplantem Tag, fließt in die Favoriten-
-- Gewichtung der Wochenplan-Generierung ein.
CREATE TABLE IF NOT EXISTS recipe_feedback (
    id           TEXT PRIMARY KEY,
    recipe_id    TEXT NOT NULL,
    planned_date TEXT NOT NULL DEFAULT '',
    liked        INTEGER NOT NULL DEFAULT 0,
    updated_at   INTEGER NOT NULL DEFAULT 0,
    deleted      INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS quick_emojis (
    id          TEXT PRIMARY KEY,
    emoji       TEXT NOT NULL DEFAULT '',
    food        TEXT NOT NULL DEFAULT '',
    quantity    REAL DEFAULT 1,
    unit        TEXT DEFAULT '',
    sort_order  INTEGER DEFAULT 0,
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

-- Key-Value Einstellungen (id = key)
CREATE TABLE IF NOT EXISTS app_settings (
    id          TEXT PRIMARY KEY,
    value       TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS weekplan_settings (
    id           TEXT PRIMARY KEY,
    plan_days    INTEGER NOT NULL DEFAULT 7,
    shopping_day INTEGER NOT NULL DEFAULT 0,
    updated_at   INTEGER NOT NULL DEFAULT 0,
    deleted      INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS weekplan_constraints (
    id                       TEXT PRIMARY KEY,
    max_meat_per_week        INTEGER NOT NULL DEFAULT 3,
    min_vegetarian_per_week  INTEGER NOT NULL DEFAULT 2,
    max_repeat_days          INTEGER NOT NULL DEFAULT 14,
    updated_at               INTEGER NOT NULL DEFAULT 0,
    deleted                  INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS off_products (
    id                  TEXT PRIMARY KEY,
    barcode             TEXT NOT NULL UNIQUE,
    name                TEXT NOT NULL DEFAULT '',
    brand               TEXT NOT NULL DEFAULT '',
    categories          TEXT NOT NULL DEFAULT '[]',
    kcal_per_unit       REAL NOT NULL DEFAULT 0.0,
    proteins            REAL NOT NULL DEFAULT 0.0,
    fats                REAL NOT NULL DEFAULT 0.0,
    carbs               REAL NOT NULL DEFAULT 0.0,
    nutri_score         TEXT NOT NULL DEFAULT '',
    nova                INTEGER NOT NULL DEFAULT 0,
    eco_score           TEXT NOT NULL DEFAULT '',
    allergenes          TEXT NOT NULL DEFAULT '[]',
    additives           TEXT NOT NULL DEFAULT '[]',
    is_organic          INTEGER NOT NULL DEFAULT 0,
    vegan               INTEGER NOT NULL DEFAULT 0,
    vegetarian          INTEGER NOT NULL DEFAULT 0,
    image_path          TEXT NOT NULL DEFAULT '',
    is_favorite         INTEGER NOT NULL DEFAULT 0,
    package_grams       REAL NOT NULL DEFAULT 0.0,
    package_grams_manual INTEGER NOT NULL DEFAULT 0,
    updated_at          INTEGER NOT NULL DEFAULT 0,
    deleted             INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS receipts (
    id                  TEXT PRIMARY KEY,
    store_id            TEXT NOT NULL DEFAULT '',
    store_name          TEXT NOT NULL DEFAULT '',
    shopping_list_id    TEXT NOT NULL DEFAULT '',
    purchase_date       INTEGER NOT NULL DEFAULT 0,
    total_amount        REAL NOT NULL DEFAULT 0.0,
    currency            TEXT NOT NULL DEFAULT 'EUR',
    image_path          TEXT NOT NULL DEFAULT '',
    local_image_uri     TEXT NOT NULL DEFAULT '',
    raw_ocr_text        TEXT NOT NULL DEFAULT '',
    status              TEXT NOT NULL DEFAULT 'scanned',
    updated_at          INTEGER NOT NULL DEFAULT 0,
    deleted             INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS receipt_items (
    id                      TEXT PRIMARY KEY,
    receipt_id              TEXT NOT NULL,
    position                INTEGER NOT NULL DEFAULT 0,
    raw_text                TEXT NOT NULL DEFAULT '',
    name                    TEXT NOT NULL DEFAULT '',
    quantity                REAL NOT NULL DEFAULT 1.0,
    unit_price              REAL NOT NULL DEFAULT 0.0,
    total_price             REAL NOT NULL DEFAULT 0.0,
    matched_shopping_item_id TEXT NOT NULL DEFAULT '',
    match_status            TEXT NOT NULL DEFAULT '',
    updated_at              INTEGER NOT NULL DEFAULT 0,
    deleted                 INTEGER NOT NULL DEFAULT 0
);

-- Phase 3a: lernendes Produkt-Lexikon je Markt (Kürzel -> Artikel) und Kategorien je Produkt.
-- Bewusst nicht in SYNC_TABLES: nur über /api/receipts/lexicon erreichbar.
CREATE TABLE IF NOT EXISTS receipt_lexicon (
    id           TEXT PRIMARY KEY,
    store_key    TEXT NOT NULL DEFAULT '',
    store_name   TEXT NOT NULL DEFAULT '',
    raw_key      TEXT NOT NULL DEFAULT '',
    raw_text     TEXT NOT NULL DEFAULT '',
    name         TEXT NOT NULL DEFAULT '',
    category     TEXT NOT NULL DEFAULT '',
    off_barcode  TEXT NOT NULL DEFAULT '',
    hits         INTEGER NOT NULL DEFAULT 0,
    updated_at   INTEGER NOT NULL DEFAULT 0,
    deleted      INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS product_categories (
    product_key  TEXT PRIMARY KEY,
    product_name TEXT NOT NULL DEFAULT '',
    category     TEXT NOT NULL DEFAULT '',
    source       TEXT NOT NULL DEFAULT '',
    updated_at   INTEGER NOT NULL DEFAULT 0
);

-- Gemeinsames Monatsbudget der Familie (Singleton id = 'global'). Wird wie
-- weekplan_constraints zentral gehalten, damit beide Handys denselben Wert sehen.
CREATE TABLE IF NOT EXISTS monthly_budgets (
    id              TEXT PRIMARY KEY,
    amount          REAL NOT NULL DEFAULT 0.0,
    warn_threshold  REAL NOT NULL DEFAULT 0.8,
    updated_at      INTEGER NOT NULL DEFAULT 0,
    deleted         INTEGER NOT NULL DEFAULT 0
);

-- Wiederverwendbare Tagesmarker-Bibliothek (wochenplan A11) – Name+Farbe getrennt
-- von der Zuordnung zu einem Tag, damit sie über die Woche konsistent bleiben.
CREATE TABLE IF NOT EXISTS weekplan_day_markers (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL DEFAULT '',
    color       TEXT NOT NULL DEFAULT '',
    updated_at  INTEGER NOT NULL DEFAULT 0,
    deleted     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS weekplan_day_marker_assignments (
    id              TEXT PRIMARY KEY,
    weekplan_day_id TEXT NOT NULL,
    marker_id       TEXT NOT NULL,
    updated_at      INTEGER NOT NULL DEFAULT 0,
    deleted         INTEGER NOT NULL DEFAULT 0
);

-- Globaler Monotonzähler für den Sync-Cursor (entkoppelt Auslieferung von
-- der Bearbeitungs-Zeit/Client-Uhr). Wird bei jedem Push hochgezählt; jeder
-- akzeptierte Schreibvorgang erhält die aktuelle Commit-Sequenz als server_seq.
CREATE TABLE IF NOT EXISTS sync_state (
    id  INTEGER PRIMARY KEY CHECK (id = 0),
    seq INTEGER NOT NULL DEFAULT 0
);
INSERT OR IGNORE INTO sync_state (id, seq) VALUES (0, 0);
"""

INDICES = [
    "CREATE INDEX IF NOT EXISTS idx_recipes_updated ON recipes(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_ingredients_recipe ON recipe_ingredients(recipe_id)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_ingredients_updated ON recipe_ingredients(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_instructions_recipe ON recipe_instructions(recipe_id)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_tags_recipe ON recipe_tags(recipe_id)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_categories_recipe ON recipe_categories(recipe_id)",
    "CREATE INDEX IF NOT EXISTS idx_shopping_items_list ON shopping_items(list_id)",
    "CREATE INDEX IF NOT EXISTS idx_shopping_items_updated ON shopping_items(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_store_aisles_store ON store_aisles(store_id)",
    "CREATE INDEX IF NOT EXISTS idx_aisle_products_name ON aisle_products(product_name)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_days_date ON weekplan_days(plan_date)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_recipes_day ON weekplan_recipes(weekplan_day_id)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_extras_day ON weekplan_extras(weekplan_day_id)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_history_recipe ON recipe_history(recipe_id)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_feedback_recipe ON recipe_feedback(recipe_id)",
    "CREATE INDEX IF NOT EXISTS idx_recipe_feedback_updated ON recipe_feedback(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_settings_updated ON weekplan_settings(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_constraints_updated ON weekplan_constraints(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_off_products_barcode ON off_products(barcode)",
    "CREATE INDEX IF NOT EXISTS idx_off_products_updated ON off_products(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_receipts_store ON receipts(store_id)",
    "CREATE INDEX IF NOT EXISTS idx_receipts_shopping_list ON receipts(shopping_list_id)",
    "CREATE INDEX IF NOT EXISTS idx_receipts_date ON receipts(purchase_date)",
    "CREATE INDEX IF NOT EXISTS idx_receipts_updated ON receipts(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_receipt_items_receipt ON receipt_items(receipt_id)",
    "CREATE INDEX IF NOT EXISTS idx_receipt_items_updated ON receipt_items(updated_at)",
    "CREATE UNIQUE INDEX IF NOT EXISTS idx_receipt_lexicon_key ON receipt_lexicon(store_key, raw_key)",
    "CREATE INDEX IF NOT EXISTS idx_receipts_day ON receipts(purchase_day)",
    "CREATE INDEX IF NOT EXISTS idx_receipts_parse_status ON receipts(parse_status)",
    "CREATE INDEX IF NOT EXISTS idx_monthly_budgets_updated ON monthly_budgets(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_day_markers_updated ON weekplan_day_markers(updated_at)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_day_marker_assignments_day ON weekplan_day_marker_assignments(weekplan_day_id)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_day_marker_assignments_marker ON weekplan_day_marker_assignments(marker_id)",
    "CREATE INDEX IF NOT EXISTS idx_weekplan_day_marker_assignments_updated ON weekplan_day_marker_assignments(updated_at)",
]


# Spalten, die nach dem ersten Release ergänzt wurden. init_db() fügt sie
# non-destruktiv zu bestehenden DBs hinzu (ALTER TABLE ... ADD COLUMN), da
# "CREATE TABLE IF NOT EXISTS" bestehende Tabellen nicht verändert.
ADDED_COLUMNS = {
    "shopping_items": [
        ("origins", "TEXT NOT NULL DEFAULT '[]'"),
        ("off_barcode", "TEXT NOT NULL DEFAULT ''"),
        ("off_product_id", "TEXT NOT NULL DEFAULT ''"),
        ("price_estimate", "REAL NOT NULL DEFAULT 0.0"),
        ("price_last_checked", "INTEGER NOT NULL DEFAULT 0"),
    ],
    "recipe_ingredients": [
        ("off_barcode", "TEXT NOT NULL DEFAULT ''"),
    ],
    "recipes": [
        ("meal_slot", "TEXT NOT NULL DEFAULT 'other'"),
        ("nutrition_kcal", "REAL NOT NULL DEFAULT 0.0"),
        ("nutrition_protein", "REAL NOT NULL DEFAULT 0.0"),
        ("nutrition_fat", "REAL NOT NULL DEFAULT 0.0"),
        ("nutrition_carbs", "REAL NOT NULL DEFAULT 0.0"),
        ("nutrition_nutri_score", "TEXT NOT NULL DEFAULT ''"),
        ("nutrition_source", "TEXT NOT NULL DEFAULT ''"),
        ("last_servings", "INTEGER NOT NULL DEFAULT 0"),
        # sync A9: Favorit und persönliche Notizen gelten für alle Geräte.
        ("is_favorite", "INTEGER NOT NULL DEFAULT 0"),
        ("personal_notes", "TEXT NOT NULL DEFAULT ''"),
    ],
    "off_products": [
        ("is_favorite", "INTEGER NOT NULL DEFAULT 0"),
        ("package_grams", "REAL NOT NULL DEFAULT 0.0"),
        ("package_grams_manual", "INTEGER NOT NULL DEFAULT 0"),
    ],
    "recipe_history": [
        ("cooked", "INTEGER NOT NULL DEFAULT 0"),
    ],
    "weekplan_days": [
        ("is_quick_day", "INTEGER NOT NULL DEFAULT 0"),
        ("is_guest_day", "INTEGER NOT NULL DEFAULT 0"),
        ("is_skipped", "INTEGER NOT NULL DEFAULT 0"),
        ("is_locked", "INTEGER NOT NULL DEFAULT 0"),
        ("appended_to_week", "TEXT NOT NULL DEFAULT ''"),
    ],
    "weekplan_recipes": [
        ("meal_slot", "TEXT NOT NULL DEFAULT ''"),
        ("is_locked", "INTEGER NOT NULL DEFAULT 0"),
    ],
    # Phase 3b: Kategorie-Schlüssel je Gang (gemeinsamer Katalog, siehe categories.py)
    "store_aisles": [
        ("category_key", "TEXT NOT NULL DEFAULT ''"),
    ],
    # Phase 3a: Bon-Felder (Uhrzeit, Filiale, Rabatte, Pfand, Einheit, Kategorie, Warteschlange)
    "receipts": [
        ("store_address", "TEXT NOT NULL DEFAULT ''"),
        ("purchase_day", "TEXT NOT NULL DEFAULT ''"),
        ("purchase_time", "TEXT NOT NULL DEFAULT ''"),
        ("discount_total", "REAL NOT NULL DEFAULT 0.0"),
        ("deposit_total", "REAL NOT NULL DEFAULT 0.0"),
        ("confidence", "REAL NOT NULL DEFAULT 1.0"),
        ("source", "TEXT NOT NULL DEFAULT ''"),
        ("parse_status", "TEXT NOT NULL DEFAULT 'none'"),
        ("parse_attempts", "INTEGER NOT NULL DEFAULT 0"),
        ("parse_claimed_at", "INTEGER NOT NULL DEFAULT 0"),
        ("parse_model", "TEXT NOT NULL DEFAULT ''"),
    ],
    "receipt_items": [
        ("unit", "TEXT NOT NULL DEFAULT ''"),
        ("discount", "REAL NOT NULL DEFAULT 0.0"),
        ("is_deposit", "INTEGER NOT NULL DEFAULT 0"),
        ("category", "TEXT NOT NULL DEFAULT ''"),
        ("off_barcode", "TEXT NOT NULL DEFAULT ''"),
        ("confidence", "REAL NOT NULL DEFAULT 1.0"),
    ],
}

# Einmalige Daten-Migrationen nach dem Anlegen neuer Spalten.
# Key: (Tabelle, Spalte) → SQL das nur läuft wenn die Spalte gerade neu angelegt wurde.
COLUMN_BACKFILL = {
    ("recipes", "meal_slot"): """
        UPDATE recipes SET meal_slot = CASE
            WHEN LOWER(meal_type) IN ('frühstück', 'breakfast') THEN 'breakfast'
            WHEN LOWER(meal_type) IN ('mittag', 'lunch', 'mittagessen') THEN 'lunch'
            WHEN LOWER(meal_type) IN ('abendessen', 'dinner', 'hauptgericht', 'hauptspeise') THEN 'dinner'
            WHEN LOWER(meal_type) IN ('dessert', 'snack', 'beilage', 'side') THEN 'snack'
            ELSE 'other'
        END
    """,
    # Phase 3a: +2 Stunden, weil Bestandswerte Mitternacht UTC oder der Scan-Zeitpunkt sind;
    # so liegt der Tag in deutscher Ortszeit richtig.
    ("receipts", "purchase_day"): """
        UPDATE receipts SET purchase_day = CASE WHEN purchase_date > 0
            THEN strftime('%Y-%m-%d', purchase_date / 1000, 'unixepoch', '+2 hours') ELSE '' END
    """,
    ("receipts", "source"): "UPDATE receipts SET source = 'legacy'",
    # Phase 3b: die zehn bisherigen Standardgänge bekommen ihren Kategorie-Schlüssel (alle anderen bleiben leer)
    ("store_aisles", "category_key"): """
        UPDATE store_aisles SET category_key = CASE aisle_name
            WHEN 'Obst & Gemüse' THEN 'obst_gemuese'
            WHEN 'Brot & Backwaren' THEN 'brot_backwaren'
            WHEN 'Milchprodukte & Eier' THEN 'milch_eier'
            WHEN 'Fleisch & Wurst' THEN 'fleisch_wurst'
            WHEN 'Fisch' THEN 'fisch'
            WHEN 'Tiefkühl' THEN 'tiefkuehl'
            WHEN 'Konserven & Trockenware' THEN 'trockenware'
            WHEN 'Getränke' THEN 'getraenke'
            WHEN 'Süßes & Snacks' THEN 'suesses_snacks'
            WHEN 'Drogerie & Haushalt' THEN 'drogerie'
            ELSE ''
        END
    """,
}


@asynccontextmanager
async def get_db():
    async with aiosqlite.connect(DB_PATH) as db:
        db.row_factory = aiosqlite.Row
        await db.execute("PRAGMA journal_mode=WAL")
        await db.execute("PRAGMA foreign_keys=ON")
        yield db


async def _ensure_columns(db):
    for table, columns in ADDED_COLUMNS.items():
        async with db.execute(f"PRAGMA table_info({table})") as cursor:
            existing = {row[1] for row in await cursor.fetchall()}
        for name, ddl in columns:
            if name not in existing:
                await db.execute(f"ALTER TABLE {table} ADD COLUMN {name} {ddl}")
                backfill = COLUMN_BACKFILL.get((table, name))
                if backfill:
                    await db.execute(backfill)


async def _ensure_server_seq(db):
    """Ergänzt non-destruktiv die server_seq-Spalte (Sync-Cursor) auf allen
    Sync-Tabellen und setzt den globalen Zähler auf das aktuelle Maximum.

    Bestehende Zeilen werden mit ihrem updated_at vorbefüllt, damit historische
    Daten weiterhin in sinnvoller Reihenfolge geliefert werden. Neue Schreib-
    vorgänge erhalten ab dann eine monotone Commit-Sequenz (siehe push_records).
    """
    for table in SYNC_TABLES + RECEIPT_TABLES:
        async with db.execute(f"PRAGMA table_info({table})") as cursor:
            existing = {row[1] for row in await cursor.fetchall()}
        if "server_seq" not in existing:
            await db.execute(
                f"ALTER TABLE {table} ADD COLUMN server_seq INTEGER NOT NULL DEFAULT 0"
            )
            await db.execute(f"UPDATE {table} SET server_seq = updated_at")
        await db.execute(
            f"CREATE INDEX IF NOT EXISTS idx_{table}_server_seq ON {table}(server_seq)"
        )

    # Globalen Zähler auf das Maximum aller server_seq heben, damit die nächste
    # Commit-Sequenz garantiert über allen bestehenden Werten liegt.
    global_max = 0
    for table in SYNC_TABLES + RECEIPT_TABLES:
        async with db.execute(f"SELECT COALESCE(MAX(server_seq), 0) FROM {table}") as cur:
            value = (await cur.fetchone())[0] or 0
            if value > global_max:
                global_max = value
    await db.execute(
        "UPDATE sync_state SET seq = MAX(seq, ?) WHERE id = 0", (global_max,)
    )


async def init_db():
    os.makedirs(os.path.dirname(DB_PATH) if os.path.dirname(DB_PATH) else ".", exist_ok=True)
    async with aiosqlite.connect(DB_PATH) as db:
        await db.executescript(SCHEMA)
        await _ensure_columns(db)
        await _ensure_server_seq(db)
        for idx in INDICES:
            await db.execute(idx)
        await db.commit()
