"""Schloss pro Rezept im Sync (wochenplan A17).

Ausführen (vom server/-Verzeichnis aus, damit `app` importierbar ist):

    cd server && python -m pytest tests/test_sync_weekplan_lock.py
"""
import asyncio
import os
import sqlite3
import sys

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from app import db  # noqa: E402
from app.models import SyncPushRequest, WeekplanRecipeRecord  # noqa: E402
from app.sync import PAYLOAD_FIELD, pull_since, push_records  # noqa: E402

FIELD = PAYLOAD_FIELD["weekplan_recipes"]


def _old_database(path: str) -> None:
    """weekplan_recipes im Stand vor A17 (ohne is_locked) mit einem Eintrag."""
    con = sqlite3.connect(path)
    con.execute(
        "CREATE TABLE weekplan_recipes (id TEXT PRIMARY KEY, weekplan_day_id TEXT NOT NULL, "
        "recipe_id TEXT NOT NULL, position INTEGER DEFAULT 0, meal_slot TEXT NOT NULL DEFAULT '', "
        "updated_at INTEGER NOT NULL DEFAULT 0, deleted INTEGER NOT NULL DEFAULT 0)"
    )
    con.execute("INSERT INTO weekplan_recipes (id, weekplan_day_id, recipe_id, updated_at) VALUES ('old', 'd0', 'r0', 1)")
    con.commit()
    con.close()


def test_lock_survives_push_and_pull_and_old_rows_default_to_unlocked(tmp_path, monkeypatch):
    path = str(tmp_path / "recipes.db")
    _old_database(path)
    monkeypatch.setattr(db, "DB_PATH", path)

    async def scenario():
        await db.init_db()
        record = WeekplanRecipeRecord(id="w1", weekplan_day_id="d1", recipe_id="r1", is_locked=1, updated_at=100)
        await push_records(SyncPushRequest(**{FIELD: [record]}))
        return await pull_since(0)

    pulled = {r.id: r for r in getattr(asyncio.run(scenario()), FIELD)}
    assert pulled["w1"].is_locked == 1
    assert pulled["old"].is_locked == 0


def test_payload_without_lock_field_stays_valid():
    assert WeekplanRecipeRecord(id="w2", weekplan_day_id="d1", recipe_id="r2", updated_at=100).is_locked == 0
