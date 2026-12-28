"""GZip für /api/sync (sync A6).

Ausführen (vom server/-Verzeichnis aus, damit `app` importierbar ist):

    cd server && python -m pytest tests/test_sync_gzip.py
"""
import os
import sys

import pytest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from fastapi.testclient import TestClient  # noqa: E402

from app import db, main, settings  # noqa: E402

KEY = {"X-Api-Key": "test-key"}


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(db, "DB_PATH", str(tmp_path / "test.db"))
    monkeypatch.setattr(settings, "API_KEY", "test-key")
    monkeypatch.setattr(settings, "RECEIPT_QUEUE_INTERVAL_SEC", 0)
    with TestClient(main.app) as c:  # startet init_db über lifespan
        yield c


def test_sync_pull_is_gzipped_when_the_client_accepts_it(client):
    r = client.get("/api/sync?since=0", headers={**KEY, "Accept-Encoding": "gzip"})
    assert r.status_code == 200
    assert r.headers["content-encoding"] == "gzip"
    assert r.json()["server_ts"] == 0


def test_sync_pull_stays_plain_without_gzip(client):
    r = client.get("/api/sync?since=0", headers={**KEY, "Accept-Encoding": "identity"})
    assert r.status_code == 200
    assert "content-encoding" not in r.headers
    assert r.json()["server_ts"] == 0


def test_sync_push_answer_is_gzipped(client):
    r = client.post("/api/sync", json={"client_ts": 1}, headers={**KEY, "Accept-Encoding": "gzip"})
    assert r.status_code == 200
    assert r.headers["content-encoding"] == "gzip"
    assert r.json()["server_ts"] == 1


def test_sync_still_requires_the_api_key(client):
    assert client.get("/api/sync?since=0").status_code == 401
    assert client.post("/api/sync", json={"client_ts": 1}).status_code == 401
