"""Angehängte Tage im Sync (wochenplan A18).

Ausführen (vom server/-Verzeichnis aus, damit `app` importierbar ist):

    cd server && python -m pytest tests/test_sync_weekplan_appended.py
"""
import asyncio
import os
import sqlite3
import sys

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from app import db  # noqa: E402
from app.models import SyncPushRequest, WeekplanDayRecord  # noqa: E402
from app.sync import PAYLOAD_FIELD, pull_since, push_records  # noqa: E402

FIELD = PAYLOAD_FIELD["weekplan_days"]


def _old_database(path: str) -> None:
    """weekplan_days im Stand vor A18 (ohne appended_to_week) mit einem Eintrag."""
    con = sqlite3.connect(path)
    con.execute(
        "CREATE TABLE weekplan_days (id TEXT PRIMARY KEY, plan_date TEXT NOT NULL DEFAULT '', "
        "note TEXT DEFAULT '', is_quick_day INTEGER NOT NULL DEFAULT 0, "
        "is_guest_day INTEGER NOT NULL DEFAULT 0, is_skipped INTEGER NOT NULL DEFAULT 0, "
        "is_locked INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL DEFAULT 0, "
        "deleted INTEGER NOT NULL DEFAULT 0)"
    )
    con.execute("INSERT INTO weekplan_days (id, plan_date, updated_at) VALUES ('old', '2026-12-07', 1)")
    con.commit()
    con.close()


def test_appended_week_survives_push_and_pull_and_old_rows_default_to_empty(tmp_path, monkeypatch):
    path = str(tmp_path / "recipes.db")
    _old_database(path)
    monkeypatch.setattr(db, "DB_PATH", path)

    async def scenario():
        await db.init_db()
        record = WeekplanDayRecord(id="d1", plan_date="2026-12-14", appended_to_week="2026-12-07", updated_at=100)
        await push_records(SyncPushRequest(**{FIELD: [record]}))
        return await pull_since(0)

    pulled = {r.id: r for r in getattr(asyncio.run(scenario()), FIELD)}
    assert pulled["d1"].appended_to_week == "2026-12-07"
    assert pulled["old"].appended_to_week == ""


def test_payload_without_appended_field_stays_valid():
    assert WeekplanDayRecord(id="d2", plan_date="2026-12-15", updated_at=100).appended_to_week == ""
