import re
from typing import Literal, Protocol

from pydantic import BaseModel, ConfigDict, Field


class StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


Stage = Literal["contact", "authority", "fear_or_reward", "isolation", "payment_ask"]
Tactic = Literal["urgency", "authority", "fear", "secrecy", "too_good_to_be_true", "otp_or_remote_access_request"]


class Message(StrictModel):
    message_id: str
    sender: str
    text: str
    ts: str


class Messages(StrictModel):
    messages: list[Message] = Field(min_length=1, max_length=200)


class Entity(StrictModel):
    type: Literal["upi", "phone", "bank_acct", "url", "name"]
    value: str


class Label(StrictModel):
    message_id: str
    stage: Stage
    tactics: list[Tactic]
    risk_delta: int = Field(ge=0, le=30)
    entities: list[Entity]
    explanation_en: str
    explanation_local: str


class Labels(StrictModel):
    labels: list[Label]


class Upload(StrictModel):
    kind: Literal["text", "whatsapp", "png", "jpeg", "wav"]
    content: str = Field(min_length=1, max_length=8_000_000)


class LlmProvider(Protocol):
    def label(self, messages: Messages, examples: list[str]) -> Labels: ...
    def ocr(self, data: bytes, mime: str) -> str: ...


class SpeechToText(Protocol):
    def transcribe(self, data: bytes) -> str: ...


def clean(text: str) -> str:
    # Strip even spaced / hyphenated digits before persistence or model input.
    return re.sub(r"\d(?:[\s.\-]*\d)*", "[redacted]", text)
