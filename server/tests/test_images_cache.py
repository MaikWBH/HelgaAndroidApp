"""Bilder dürfen unbegrenzt aus dem Cache kommen (sync A5).

Ausführen (vom server/-Verzeichnis aus, damit `app` importierbar ist):

    cd server && python -m pytest tests/test_images_cache.py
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
    monkeypatch.setattr(settings, "IMAGES_DIR", tmp_path)
    with TestClient(main.app) as c:
        yield c


def test_image_may_be_cached_forever(client, tmp_path):
    (tmp_path / "abc.jpg").write_bytes(b"\xff\xd8\xff")
    r = client.get("/api/images/abc.jpg", headers=KEY)
    assert r.status_code == 200
    assert r.headers["cache-control"] == "private, max-age=31536000, immutable"


def test_missing_image_is_404(client):
    assert client.get("/api/images/fehlt.jpg", headers=KEY).status_code == 404
