"""Anbieter-Schicht für KI-Aufrufe (Phase 4, S7): Modellwahl, Nutzlasten und HTTP zu OpenAI und Anthropic.

Konfiguration kommt zur Aufrufzeit aus `settings`. Prompts und Auswertung der Antworten stehen in `ai.py`.
"""
import json
import logging
from typing import AsyncIterator

import httpx

from . import settings

logger = logging.getLogger(__name__)

ANTHROPIC_BASE = "https://api.anthropic.com/v1"


class AiUpstreamError(Exception):
    """Der KI-Anbieter war nicht erreichbar, lehnte ab oder antwortete unbrauchbar.

    Die Meldung enthält nie Schlüssel oder Antwortkörper; Details stehen im Log.
    """

    def __init__(self, message: str, status: int | None = None):
        super().__init__(message)
        self.status = status


# Antwortformen, die beim Auslesen der JSON-Antwort scheitern können.
_SHAPE_ERRORS = (KeyError, IndexError, TypeError, ValueError, AttributeError)


def _status_error(exc: httpx.HTTPStatusError) -> AiUpstreamError:
    status = exc.response.status_code
    logger.warning("KI-Anbieter antwortete mit Status %s", status)
    return AiUpstreamError(f"KI-Anbieter antwortete mit Status {status}", status)


def _unreachable(exc: httpx.RequestError) -> AiUpstreamError:
    logger.warning("KI-Anbieter nicht erreichbar (%s)", type(exc).__name__)
    return AiUpstreamError("KI-Anbieter nicht erreichbar")


def _unexpected(exc: Exception) -> AiUpstreamError:
    logger.warning("unerwartete Antwort des KI-Anbieters (%s)", type(exc).__name__)
    return AiUpstreamError("unerwartete Antwort des KI-Anbieters")


async def _post_json(url: str, headers: dict, payload: dict) -> dict:
    """POST mit JSON-Antwort; Fehler werden in AiUpstreamError übersetzt."""
    async with httpx.AsyncClient(timeout=120) as client:
        try:
            resp = await client.post(url, headers=headers, json=payload)
            resp.raise_for_status()
            obj = resp.json()
        except httpx.HTTPStatusError as exc:
            raise _status_error(exc) from None
        except httpx.RequestError as exc:
            raise _unreachable(exc) from None
        except ValueError as exc:  # kein gültiges JSON
            raise _unexpected(exc) from None
    if not isinstance(obj, dict):
        raise _unexpected(TypeError("Antwort ist kein Objekt"))
    return obj


def _openai_text(obj: dict) -> str:
    try:
        return obj["choices"][0]["message"].get("content") or ""
    except _SHAPE_ERRORS as exc:
        raise _unexpected(exc) from None


def _anthropic_text(obj: dict) -> str:
    try:
        return "".join(p.get("text", "") for p in obj.get("content", []) if p.get("type") == "text")
    except _SHAPE_ERRORS as exc:
        raise _unexpected(exc) from None

DEFAULT_MODEL = {
    "openai": "gpt-4o-mini",
    "anthropic": "claude-haiku-4-5-20251001",
}

# Referenzmodelle für das Testset-Skript (Vergleich gegen das Bon-Modell). Dichte deutsche
# Bons haben früher kleine Modelle überfordert (Sonnet ~97 % vs. Mini deutlich darunter).
DEFAULT_VISION_MODEL = {
    "openai": "gpt-4o",
    "anthropic": "claude-sonnet-4-6",
}

# Bon-Modell (Entscheidung Phase 3: günstigstes Modell, Qualität per Testset geprüft).
DEFAULT_RECEIPT_MODEL = {
    "openai": "gpt-4o-mini",
    "anthropic": "claude-haiku-5-5",
}

# Modelle, die keine Sampling-Parameter (temperature/top_p/top_k) akzeptieren und
# stattdessen output_config.effort verwenden.
_EFFORT_MODEL_PREFIXES = (
    "claude-haiku-5", "claude-sonnet-5", "claude-opus-5", "claude-opus-4-7",
    "claude-opus-4-8", "claude-fable", "claude-mythos",
)

RECEIPT_MAX_TOKENS = 16000


def _openai_base() -> str:
    return settings.AI_API_BASE or "https://api.openai.com/v1"


# ── Modellwahl ────────────────────────────────────────────────────────────────

def text_model() -> str:
    return settings.AI_MODEL or DEFAULT_MODEL.get(settings.AI_PROVIDER, "gpt-4o-mini")


def vision_model() -> str:
    """Modell für Bild-Eingaben (Kassenbon-Erkennung).

    Reihenfolge:
    1. settings.AI_VISION_MODEL – explizite Wahl (empfohlen, um z. B. Sonnet zu erzwingen).
    2. settings.AI_MODEL – falls bewusst gesetzt, respektieren wir die Nutzerwahl.
    3. Starker Provider-Default (NICHT der günstige Text-Default), weil dichte
       deutsche Bons sonst unzuverlässig erkannt werden.
    """
    return settings.AI_VISION_MODEL or settings.AI_MODEL or DEFAULT_VISION_MODEL.get(settings.AI_PROVIDER, "gpt-4o")


def receipt_model() -> str:
    """Modell für alle Bon-Aufrufe. settings.AI_VISION_MODEL wirkt hier bewusst nicht mehr."""
    return settings.AI_RECEIPT_MODEL or DEFAULT_RECEIPT_MODEL.get(settings.AI_PROVIDER, "gpt-4o-mini")


def uses_effort(model: str) -> bool:
    return model.startswith(_EFFORT_MODEL_PREFIXES)


def receipt_payload(model: str, system: str, content: list) -> dict:
    """Anthropic-Nutzlast für Bon-Aufrufe (nicht gestreamt).

    Neue Modelle (z. B. Haiku 5.5) lehnen Sampling-Parameter mit HTTP 400 ab: dort
    `output_config.effort` statt `temperature`, und kein `thinking`.
    """
    payload: dict = {
        "model": model,
        "system": system,
        "max_tokens": RECEIPT_MAX_TOKENS,
        "messages": [{"role": "user", "content": content}],
    }
    if uses_effort(model):
        payload["output_config"] = {"effort": settings.AI_RECEIPT_EFFORT}
    else:
        payload["temperature"] = 0
    return payload


# ── Header (Basis-URL separat: _openai_base() bzw. ANTHROPIC_BASE) ────────────

def _require_ai_key() -> str:
    """Leerer KI-Schlüssel: gar nicht erst beim Anbieter anfragen (502 „KI-Dienst hat nicht geantwortet“)."""
    key = settings.AI_API_KEY
    if not key:
        logger.warning("KI-Schlüssel fehlt (AI_API_KEY)")
        raise AiUpstreamError("KI-Schlüssel fehlt")
    return key


def openai_headers() -> dict:
    return {"Authorization": f"Bearer {_require_ai_key()}", "Content-Type": "application/json"}


def anthropic_headers() -> dict:
    return {
        "x-api-key": _require_ai_key(),
        "anthropic-version": "2023-06-01",
        "content-type": "application/json",
    }


# ── Text-Stream (SSE vom Anbieter) ────────────────────────────────────────────

async def stream_text(system: str, user: str) -> AsyncIterator[str]:
    if settings.AI_PROVIDER == "anthropic":
        async for chunk in _stream_anthropic(system, user):
            yield chunk
    else:
        async for chunk in _stream_openai(system, user):
            yield chunk


def _bad_frame() -> AiUpstreamError:
    logger.warning("Unerwarteter KI-Stream-Frame")
    return AiUpstreamError("Unerwartete Stream-Antwort")


def _openai_delta(data: str) -> str:
    """Text eines OpenAI-Frames; kein JSON (Keep-Alive) → leer, falsche Form → AiUpstreamError."""
    try:
        obj = json.loads(data)
    except json.JSONDecodeError:
        return ""
    if not isinstance(obj, dict):
        raise _bad_frame()
    choices = obj.get("choices")
    if not isinstance(choices, list):
        raise _bad_frame()
    if not choices:
        return ""
    first = choices[0]
    delta = first.get("delta") if isinstance(first, dict) else None
    if not isinstance(delta, dict):
        raise _bad_frame()
    text = delta.get("content") or ""
    return text if isinstance(text, str) else ""


def _anthropic_delta(data: str) -> str:
    """Text eines Anthropic-Frames; `error`-Event und falsche Form → AiUpstreamError."""
    try:
        obj = json.loads(data)
    except json.JSONDecodeError:
        return ""
    if not isinstance(obj, dict):
        raise _bad_frame()
    kind = obj.get("type")
    if kind == "error":
        logger.warning("Anbieter meldet Fehler im KI-Stream")
        raise AiUpstreamError("Anbieter meldet Fehler im Stream")
    if kind != "content_block_delta":
        return ""
    delta = obj.get("delta")
    if not isinstance(delta, dict):
        raise _bad_frame()
    text = delta.get("text") or ""
    return text if isinstance(text, str) else ""


async def _stream_openai(system: str, user: str) -> AsyncIterator[str]:
    base = _openai_base()
    headers = openai_headers()
    payload = {
        "model": text_model(),
        "messages": [{"role": "system", "content": system}, {"role": "user", "content": user}],
        "temperature": 0.7,
        "stream": True,
    }
    async with httpx.AsyncClient(timeout=120) as client:
        try:
            async with client.stream("POST", f"{base}/chat/completions",
                                     headers=headers, json=payload) as resp:
                resp.raise_for_status()
                async for line in resp.aiter_lines():
                    if not line.startswith("data:"):
                        continue
                    data = line[5:].strip()
                    if data == "[DONE]":
                        break
                    delta = _openai_delta(data)
                    if delta:
                        yield delta
        except httpx.HTTPStatusError as exc:
            raise _status_error(exc) from None
        except httpx.RequestError as exc:
            raise _unreachable(exc) from None


async def _stream_anthropic(system: str, user: str) -> AsyncIterator[str]:
    headers = anthropic_headers()
    payload = {
        "model": text_model(),
        "system": system,
        "messages": [{"role": "user", "content": user}],
        "max_tokens": 4096,
        "temperature": 0.7,
        "stream": True,
    }
    async with httpx.AsyncClient(timeout=120) as client:
        try:
            async with client.stream("POST", f"{ANTHROPIC_BASE}/messages",
                                     headers=headers, json=payload) as resp:
                resp.raise_for_status()
                async for line in resp.aiter_lines():
                    if not line.startswith("data:"):
                        continue
                    data = line[5:].strip()
                    delta = _anthropic_delta(data)
                    if delta:
                        yield delta
        except httpx.HTTPStatusError as exc:
            raise _status_error(exc) from None
        except httpx.RequestError as exc:
            raise _unreachable(exc) from None


async def complete_text(system: str, user: str) -> str:
    """Sammelt den Text-Stream komplett zu einer Antwort."""
    chunks = []
    async for chunk in stream_text(system, user):
        chunks.append(chunk)
    return "".join(chunks)


# ── Vision (Bild-Eingabe, einmaliger Aufruf) ──────────────────────────────────

def openai_user_content(user_text: str, images: list[tuple[str, str]]) -> list[dict]:
    # "high" erzwingt die hochauflösende Bildanalyse – wichtig, damit kleiner Druck
    # (Bon-Artikel, Rezepttext) nicht verschluckt wird.
    return [{"type": "text", "text": user_text}] + [
        {"type": "image_url", "image_url": {"url": f"data:{mime};base64,{b64}", "detail": "high"}}
        for b64, mime in images
    ]


def anthropic_user_content(user_text: str, images: list[tuple[str, str]]) -> list[dict]:
    return [
        {"type": "image", "source": {"type": "base64", "media_type": mime, "data": b64}}
        for b64, mime in images
    ] + [{"type": "text", "text": user_text}]


async def vision_text(system: str, user_text: str, images: list[tuple[str, str]]) -> str:
    """Ein Vision-Aufruf mit einem oder mehreren Bildern `(base64, mime)` in einer Nachricht."""
    if settings.AI_PROVIDER == "anthropic":
        return await _vision_anthropic(system, user_text, images)
    return await _vision_openai(system, user_text, images)


async def _vision_openai(system: str, user_text: str, images: list[tuple[str, str]]) -> str:
    payload = {
        "model": vision_model(),
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": openai_user_content(user_text, images)},
        ],
        "temperature": 0,
    }
    obj = await _post_json(f"{_openai_base()}/chat/completions", openai_headers(), payload)
    return _openai_text(obj)


async def _vision_anthropic(system: str, user_text: str, images: list[tuple[str, str]]) -> str:
    # receipt_payload lässt `temperature` bei neuen Modellen weg (sonst HTTP 400).
    payload = receipt_payload(vision_model(), system, anthropic_user_content(user_text, images))
    obj = await _post_json(f"{ANTHROPIC_BASE}/messages", anthropic_headers(), payload)
    return _anthropic_text(obj)


# ── Bon-Aufruf (einmalig, mit oder ohne Bild, Bon-Modell) ─────────────────────

async def receipt_text(system: str, user_text: str, image_b64: str | None = None,
                       mime_type: str = "image/jpeg", model: str | None = None) -> str:
    """Einmaliger Bon-Aufruf mit dem Bon-Modell, mit oder ohne Bild."""
    used_model = model or receipt_model()
    if settings.AI_PROVIDER == "anthropic":
        content: list = []
        if image_b64:
            content.append({"type": "image", "source": {
                "type": "base64", "media_type": mime_type, "data": image_b64}})
        content.append({"type": "text", "text": user_text})
        payload = receipt_payload(used_model, system, content)
        obj = await _post_json(f"{ANTHROPIC_BASE}/messages", anthropic_headers(), payload)
        return _anthropic_text(obj)

    base = _openai_base()
    headers = openai_headers()
    if image_b64:
        user_content: object = [
            {"type": "text", "text": user_text},
            {"type": "image_url",
             "image_url": {"url": f"data:{mime_type};base64,{image_b64}", "detail": "high"}},
        ]
    else:
        user_content = user_text
    payload = {
        "model": used_model,
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": user_content},
        ],
        "temperature": 0,
    }
    obj = await _post_json(f"{base}/chat/completions", headers, payload)
    return _openai_text(obj)
