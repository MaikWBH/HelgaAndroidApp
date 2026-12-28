"""Rezept aus Fotos lesen (rezepte A14): POST /api/ai/import-photo.

    cd server && python -m pytest tests/test_import_photo.py
"""
import os
import sys

import pytest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from fastapi.testclient import TestClient  # noqa: E402

from app import ai, ai_client, db, main, settings  # noqa: E402

KEY = {"X-Api-Key": "test-key"}


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(db, "DB_PATH", str(tmp_path / "test.db"))
    monkeypatch.setattr(settings, "API_KEY", "test-key")
    monkeypatch.setattr(settings, "RECEIPT_QUEUE_INTERVAL_SEC", 0)
    with TestClient(main.app) as c:
        yield c


RAW = '''```json
{"name": "Linsensuppe", "recipe_yield": "4 Portionen", "prep_time_minutes": 15, "cook_time_minutes": 45,
 "ingredients": ["200 g rote Linsen", "Für die Einlage:", "1 Zwiebel", " "],
 "instructions": ["Zwiebel würfeln.", "", "Alles 45 Minuten köcheln."],
 "tags": ["Suppe", "Eintopf", "Linsen", "Winter", "Schnell", "Vegan"],
 "protein_type": "vegan", "effort": "mittel", "cuisine": "klingonisch", "meal_slot": "brunch", "season_fit": "winter"}
```'''
ONE_PHOTO = {"images": [{"image_base64": "AAA"}]}


def test_parse_reads_the_recipe():
    r = ai.parse_recipe_photo_json(RAW)
    assert (r.name, r.recipe_yield) == ("Linsensuppe", "4 Portionen")
    assert [(i.quantity, i.unit, i.food) for i in r.ingredients] == [(200.0, "g", "rote Linsen"), (1.0, "", "Zwiebel")]
    assert [s.text for s in r.instructions] == ["Zwiebel würfeln.", "Alles 45 Minuten köcheln."]
    assert (r.prep_time, r.cook_time, r.total_time) == ("PT15M", "PT45M", "")
    assert r.tags == ["Suppe", "Eintopf", "Linsen", "Winter", "Schnell"]
    assert (r.protein_type, r.effort, r.cuisine, r.meal_slot, r.season_fit) == ("vegan", "mittel", "", "other", "winter")
    assert (r.source_url, r.image_url) == ("", "")


def test_parse_without_recipe_is_none():
    assert ai.parse_recipe_photo_json("Auf dem Bild ist eine Katze.") is None
    assert ai.parse_recipe_photo_json('{"name": "", "ingredients": [], "instructions": []}') is None
    assert ai.parse_recipe_photo_json('{"name": "Kaputt",') is None


def test_parse_names_an_untitled_recipe():
    assert ai.parse_recipe_photo_json('{"ingredients": ["1 Ei"]}').name == "Rezept vom Foto"


def test_one_image_keeps_the_receipt_payload():
    assert ai_client.openai_user_content("t", [("AAA", "image/jpeg")]) == [
        {"type": "text", "text": "t"},
        {"type": "image_url", "image_url": {"url": "data:image/jpeg;base64,AAA", "detail": "high"}},
    ]
    assert ai_client.anthropic_user_content("t", [("AAA", "image/jpeg")]) == [
        {"type": "image", "source": {"type": "base64", "media_type": "image/jpeg", "data": "AAA"}},
        {"type": "text", "text": "t"},
    ]


def test_vision_content_keeps_the_photo_order():
    images = [("AAA", "image/jpeg"), ("BBB", "image/png")]
    assert [p["image_url"]["url"] for p in ai_client.openai_user_content("t", images)[1:]] == [
        "data:image/jpeg;base64,AAA", "data:image/png;base64,BBB"]
    assert [p["source"]["data"] for p in ai_client.anthropic_user_content("t", images)[:2]] == ["AAA", "BBB"]


def test_all_photos_go_into_one_call(client, monkeypatch):
    calls = []

    async def fake_vision(system, user_text, images):
        calls.append(images)
        return RAW

    monkeypatch.setattr(ai_client, "vision_text", fake_vision)
    body = {"images": [{"image_base64": "AAA"}, {"image_base64": "BBB", "mime_type": "image/png"}]}
    r = client.post("/api/ai/import-photo", json=body, headers=KEY)
    assert r.status_code == 200 and r.json()["name"] == "Linsensuppe"
    assert calls == [[("AAA", "image/jpeg"), ("BBB", "image/png")]]


@pytest.mark.parametrize("count", [0, 4])
def test_one_to_three_photos(client, count):
    body = {"images": [{"image_base64": "AAA"}] * count}
    assert client.post("/api/ai/import-photo", json=body, headers=KEY).status_code == 422


def test_no_recipe_on_the_photos_is_422(client, monkeypatch):
    async def fake_vision(*_, **__):
        return "Kein Rezept zu sehen."

    monkeypatch.setattr(ai_client, "vision_text", fake_vision)
    r = client.post("/api/ai/import-photo", json=ONE_PHOTO, headers=KEY)
    assert r.status_code == 422 and r.json()["detail"] == "Auf den Fotos wurde kein Rezept erkannt"


def test_unreachable_ai_is_502(client, monkeypatch):
    async def fake_vision(*_, **__):
        raise ai_client.AiUpstreamError("weg")

    monkeypatch.setattr(ai_client, "vision_text", fake_vision)
    r = client.post("/api/ai/import-photo", json=ONE_PHOTO, headers=KEY)
    assert r.status_code == 502 and r.json()["detail"] == "KI-Dienst hat nicht geantwortet"


def test_photo_import_needs_the_api_key(client):
    assert client.post("/api/ai/import-photo", json=ONE_PHOTO).status_code == 401
