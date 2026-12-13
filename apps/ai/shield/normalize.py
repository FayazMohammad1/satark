import base64
import binascii
import hashlib
import json
import logging
import os
import re
import subprocess
from pathlib import Path

from .models import Message, Messages, clean
from .providers import Whisper

ROOT = Path(os.getenv("SATARK_DATA") or (Path(__file__).resolve().parents[3] / "eval"))
EXPORT = re.compile(r"^\[?(\d{1,4}[/.\-]\d{1,2}[/.\-]\d{1,4},?\s+\d{1,2}:\d{2}(?::\d{2})?(?:\s*[APap][Mm])?)\]?\s*(?:-\s*)?([^:]{1,80}):\s*(.*)$")


def parse(text, export=False):
    rows = []
    for line in text.splitlines():
        line = line.strip().lstrip("\u200e\ufeff")
        if not line:
            continue
        match = EXPORT.match(line)
        if match:
            ts, sender, body = match.groups()
        elif export and rows and not re.match(r"(?:You|Me|User|Sender|Scammer):", line, re.IGNORECASE):
            rows[-1]["text"] += "\n" + clean(line)
            continue
        else:
            match = re.match(r"(You|Me|User|Sender|Scammer):\s*(.*)", line, re.IGNORECASE)
            sender, body = match.groups() if match else ("Sender", line)
            ts = ""
        rows.append({
            "message_id": f"m_{len(rows) + 1}",
            "sender": "user" if sender.lower() in {"you", "me", "user"} else "scammer",
            "ts": ts,
            "text": clean(body),
        })
    if not rows or len(rows) > 200 or sum(len(r["text"]) for r in rows) > 64000:
        raise ValueError("Invalid transcript length")
    return Messages(messages=[Message(**r) for r in rows])


def normalize(upload, llm):
    if upload.kind in {"text", "whatsapp"}:
        return parse(upload.content, upload.kind == "whatsapp")
    try:
        data = base64.b64decode(upload.content, validate=True)
    except binascii.Error as exc:
        raise ValueError("Invalid media encoding") from exc
    accepted = json.loads((ROOT / "media/manifest.json").read_text())
    if accepted.get(hashlib.sha256(data).hexdigest()) != upload.kind:
        raise ValueError("Use a reviewed synthetic media fixture")
    if upload.kind == "wav":
        transcript = Whisper().transcribe(data)
        return parse(re.sub(r"(?<=[.!?।]) +", "\n", transcript))
    if llm:
        try:
            return parse(llm.ocr(data, "image/" + upload.kind))
        except Exception:  # noqa: BLE001 - Any provider failure should fall back to local OCR.
            logging.getLogger("uvicorn.error").warning("Provider OCR failed, retrying with Tesseract")
    result = subprocess.run(["tesseract", "stdin", "stdout", "-l", "eng+tam"], input=data,
                            capture_output=True, check=True, timeout=30)
    return parse(result.stdout.decode())
