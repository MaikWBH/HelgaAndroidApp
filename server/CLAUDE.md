# CLAUDE.md — HelgaSyncServer

## Zweck

Schlankes FastAPI-Backend das ausschließlich als Datenhub für die Helga Android App dient. Kein HTML, keine Templates – nur JSON-API, KI-Proxy und Bild-Storage. Langfristig ersetzt dieses Backend die Flask-Helga-App vollständig.

---

## Stack

| Bereich | Entscheidung |
|---------|--------------|
| Framework | FastAPI + uvicorn |
| Datenbank | SQLite via aiosqlite (async) |
| KI | httpx-Streaming zu OpenAI / Anthropic |
| Auth | `X-Api-Key`-Header (Shared Secret) |
| Deployment | Docker + Makefile |

---

## Struktur

```
app/
├── main.py       # Alle Routen, Auth-Middleware
├── db.py         # Schema, init_db(), get_db(), SYNC_TABLES, now_ms()
├── models.py     # Pydantic-Modelle (SyncPayload, DTOs für KI)
├── sync.py       # pull_since(), push_records() – LWW-Merge
└── ai.py         # stream_generate(), stream_remix(), classify()
scripts/
└── migrate_from_helga.py  # Einmalige Migration
data/             # Volume-Mount (gitignored): recipes.db, images/
```

---

## Sync-Protokoll

Jede Tabelle hat `updated_at` (Unix-ms) und `deleted` (0/1). Last-Write-Wins: höherer `updated_at` gewinnt.

```
GET  /api/sync?since=<ts>   → SyncPullResponse (alle Änderungen nach ts)
POST /api/sync              → SyncPushRequest  → SyncPullResponse (server-wins zurück)
```

Neue Tabellen im Schema erfordern:
1. `CREATE TABLE` in `db.py → SCHEMA`
2. Spalten in `db.py → TABLE_COLUMNS`
3. Pydantic-Model in `models.py`
4. Felder in `SyncPayload` und `PAYLOAD_FIELD` in `sync.py`

---

## KI-Endpunkte

| Endpunkt | Verhalten |
|----------|-----------|
| `POST /api/ai/generate` | SSE-Stream: Rezept aus Prompt generieren |
| `POST /api/ai/remix` | SSE-Stream: Rezept abwandeln |
| `POST /api/ai/classify` | JSON: 5 Felder (protein_type, effort, cuisine, meal_slot, season_fit) |
| `POST /api/ai/import-url` | JSON: Rezept von einer Adresse lesen (schema.org) |
| `POST /api/ai/import-photo` | JSON: Rezept aus 1–3 Fotos (base64) per Vision-Modell lesen, inkl. Einordnung; 422 ohne Rezept, 502 wenn die KI nicht antwortet |
| `POST /api/ai/parse-receipt` | JSON: Kassenbon-Foto (base64) per Vision-Modell auslesen → store_name, purchase_date, total_amount, items[] |

**Hinweis Vision:** `parse-receipt` nutzt ein **eigenes, stärkeres** Modell als die
günstigen Text-Defaults, weil dichte deutsche Kassenbons Mini-/Haiku-Modelle
überfordern. Modellwahl in `_vision_model()`:
1. `AI_VISION_MODEL` (env) – explizite Wahl, empfohlen (z. B. `claude-sonnet-4-6`).
2. `AI_MODEL` (env) – falls bewusst gesetzt, wird es respektiert.
3. Starker Provider-Default: OpenAI `gpt-4o`, Anthropic `claude-sonnet-4-6`.

Das Modell muss bild-fähig sein, sonst greift in der App der On-Device-OCR-Fallback.
Bilder werden mit `detail: high` (OpenAI) bzw. in voller Auflösung (Anthropic)
gesendet, damit kleiner Bon-Druck lesbar bleibt.

SSE-Format: `data: <chunk>\n\n`, Abschluss: `data: [DONE]\n\n`. Zeilenumbrüche im Chunk als `\n` escaped.

---

## Deployment

Produktiv läuft der Server **nicht** aus diesem Clone, sondern als Git-Submodule im Homelab-Repo `server_home_lab` (`apps/helga`, Service `helga-sync`, Port 8000, öffentlich über `food.rockshomeassistant.casa` per Cloudflare Tunnel). `docker-compose.prod.yml` bleibt die maßgebliche Compose-Datei. Das Homelab legt nur ein Override darüber (Datenpfad, Containername).

```bash
# Lokal entwickeln (unabhängig vom Homelab)
cp .env.example .env   # API_KEY + AI_API_KEY befüllen
make dev

# Neue Version ausrollen
git tag vX.Y.Z && git push --tags
# dann in server_home_lab: scripts/app.sh bump helga vX.Y.Z → commit → Release → scripts/deploy.sh

# Helga-Daten importieren (einmalig)
make migrate           # Pfad zur Helga-DB im Makefile-Rezept anpassen
```

Da die API öffentlich erreichbar ist, muss `API_KEY` in Produktion gesetzt sein. Ohne ihn ist `require_auth` offen, und `validate-env.sh` im Homelab bricht deshalb ab.

Alle weiteren Befehle: `make help`

---

## Konventionen

- Auth immer über `Depends(require_auth)` – nie weglassen (API hängt öffentlich im Internet)
- Pfad-Traversal bei Bildabruf abwehren: `Path(filename).name`
- Schema-Änderungen sind **nicht destruktiv** – nur `ALTER TABLE ... ADD COLUMN`
- `deleted = 1` ist Soft-Delete – nie physisch löschen (würde Sync brechen)
