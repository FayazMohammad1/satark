import hashlib
import json
import logging
import uuid
from functools import lru_cache
from typing import Protocol

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from .models import Labels, Messages, Upload, clean
from .normalize import ROOT, normalize
from .offline import classify
from .providers import provider
from .retrieval import retrieve
from .review import router

app = FastAPI(docs_url=None, redoc_url=None)
app.include_router(router)
log = logging.getLogger("uvicorn.error")


class CacheStore(Protocol):
    def get(self, messages: Messages) -> Labels | None: ...


class DemoCache:
    def __init__(self):
        self.entries = json.loads((ROOT / "demo-cache.json").read_text())

    def get(self, messages):
        value = self.entries.get(fingerprint(messages))
        return Labels.model_validate(value) if value else None


def fingerprint(messages):
    return hashlib.sha256(messages.model_dump_json().encode()).hexdigest()


@lru_cache(maxsize=1)
def cache() -> CacheStore:
    return DemoCache()


@app.middleware("http")
async def request_log(request: Request, call_next):
    rid = request.headers.get("x-request-id", "")
    try:
        rid = str(uuid.UUID(rid))
    except ValueError:
        rid = str(uuid.uuid4())
    try:
        response = await call_next(request)
    except Exception:  # noqa: BLE001 - Keep dependency errors private at the HTTP boundary.
        response = JSONResponse({"detail": "Analysis dependency unavailable"}, status_code=503)
    response.headers["X-Request-Id"] = rid
    log.info("request", extra={"request_id": rid, "path": request.url.path, "status": response.status_code})
    return response


@app.exception_handler(RequestValidationError)
async def invalid(request, error):
    return JSONResponse({"detail": "Invalid request"}, status_code=422)


@app.get("/internal/health")
def health():
    return {"status": "ok"}


@app.post("/internal/normalize", response_model=Messages)
def normalize_input(upload: Upload):
    try:
        return normalize(upload, provider())
    except ValueError as exc:
        raise HTTPException(422, "Invalid or unreviewed synthetic input") from exc


@app.post("/internal/label", response_model=Labels)
def label(messages: Messages):
    for m in messages.messages:
        m.text = clean(m.text)
    saved = cache().get(messages)
    if saved:
        return saved
    examples = retrieve(" ".join(m.text for m in messages.messages))
    llm = provider()
    result = llm.label(messages, examples) if llm else classify(messages)
    return validate_labels(messages, result)


def validate_labels(messages: Messages, result: Labels) -> Labels:
    if [x.message_id for x in result.labels] != [m.message_id for m in messages.messages]:
        raise HTTPException(502, "Provider returned mismatched message IDs")
    for row in result.labels:
        row.explanation_en = clean(row.explanation_en)
        row.explanation_local = clean(row.explanation_local)
        row.entities = [e for e in row.entities if clean(e.value) == e.value]
    return result
