"""Favorit und persönliche Notizen im Sync (sync A9).

Ausführen (vom server/-Verzeichnis aus, damit `app` importierbar ist):

    cd server && python -m pytest tests/test_sync_recipe_extras.py
"""
import asyncio
import os
import sqlite3
import sys

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from app import db  # noqa: E402
from app.models import RecipeRecord, SyncPushRequest  # noqa: E402
from app.sync import pull_since, push_records  # noqa: E402


def _back_to_old_schema_with_one_recipe(path: str) -> None:
    """recipes im Stand vor sync A9 (ohne is_favorite/personal_notes) mit einem bereits
    gesyncten Rezept."""
    con = sqlite3.connect(path)
    con.execute("ALTER TABLE recipes DROP COLUMN is_favorite")
    con.execute("ALTER TABLE recipes DROP COLUMN personal_notes")
    con.execute("INSERT INTO recipes (id, name, updated_at, server_seq) VALUES ('old', 'Altes Rezept', 1, 1)")
    con.commit()
    con.close()


def test_extras_survive_push_and_pull_and_existing_rows_default_empty(tmp_path, monkeypatch):
    path = str(tmp_path / "recipes.db")
    monkeypatch.setattr(db, "DB_PATH", path)

    async def scenario():
        await db.init_db()
        _back_to_old_schema_with_one_recipe(path)
        await db.init_db()
        record = RecipeRecord(id="r1", name="Apfelkuchen", is_favorite=1, personal_notes="Mit Zimt", updated_at=100)
        await push_records(SyncPushRequest(recipes=[record]))
        return await pull_since(0)

    pulled = {r.id: r for r in asyncio.run(scenario()).recipes}
    assert (pulled["r1"].is_favorite, pulled["r1"].personal_notes) == (1, "Mit Zimt")
    assert (pulled["old"].is_favorite, pulled["old"].personal_notes) == (0, "")


def test_push_without_extras_keeps_server_values(tmp_path, monkeypatch):
    monkeypatch.setattr(db, "DB_PATH", str(tmp_path / "recipes.db"))

    async def scenario():
        await db.init_db()
        await push_records(SyncPushRequest(recipes=[
            RecipeRecord(id="r1", name="Alt", is_favorite=1, personal_notes="Mit Zimt", updated_at=100),
        ]))
        # Ein Handy mit der alten App kennt die beiden Felder nicht und schickt sie nicht mit.
        await push_records(SyncPushRequest.model_validate_json(
            '{"client_ts": 1, "recipes": [{"id": "r1", "name": "Neu", "updated_at": 200}]}'
        ))
        return await pull_since(0)

    r1 = asyncio.run(scenario()).recipes[0]
    assert (r1.name, r1.is_favorite, r1.personal_notes) == ("Neu", 1, "Mit Zimt")


def test_pull_announces_recipe_extras(tmp_path, monkeypatch):
    monkeypatch.setattr(db, "DB_PATH", str(tmp_path / "recipes.db"))

    async def scenario():
        await db.init_db()
        return await pull_since(0)

    assert "recipe_extras" in asyncio.run(scenario()).features
