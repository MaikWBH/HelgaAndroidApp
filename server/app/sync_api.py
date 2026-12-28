"""Sync-Endpunkte (Phase 4, S4): GET und POST /api/sync."""
import gzip

from fastapi import APIRouter, Depends, Query, Request
from fastapi.responses import Response

from .auth import require_auth
from .models import SyncPullResponse, SyncPushRequest
from .sync import pull_since, push_records

router = APIRouter(dependencies=[Depends(require_auth)])


def _sync_response(request: Request, body: SyncPullResponse) -> Response:
    """Sync-Antwort als JSON, gzip-komprimiert, wenn der Client es annimmt (sync A6).

    Bewusst nur hier und keine GZipMiddleware: Die puffert in Starlette 0.41 auch die
    SSE-Antworten der KI, die dann nicht mehr Stück für Stück ankämen.
    Probe 2026-12-09: voller Pull mit 200 Rezepten 836 KB → 112 KB.
    """
    raw = body.model_dump_json().encode()
    if "gzip" in request.headers.get("accept-encoding", "").lower():
        return Response(
            content=gzip.compress(raw, compresslevel=6),
            media_type="application/json",
            headers={"Content-Encoding": "gzip", "Vary": "Accept-Encoding"},
        )
    return Response(content=raw, media_type="application/json")


@router.get("/api/sync", response_model=SyncPullResponse)
async def sync_pull(request: Request, since: int = Query(default=0, alias="since")):
    return _sync_response(request, await pull_since(since))


@router.post("/api/sync", response_model=SyncPullResponse)
async def sync_push(request: Request, payload: SyncPushRequest):
    return _sync_response(request, await push_records(payload))
