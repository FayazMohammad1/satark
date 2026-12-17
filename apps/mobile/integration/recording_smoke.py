"""Opt-in synthetic provider smoke test. Uses local demo accounts and billable APIs."""
import base64
import datetime
import http.cookiejar
import json
import os
import uuid
from urllib.request import HTTPCookieProcessor, Request, build_opener

BASE = "http://127.0.0.1:3000"


def api(client, path, body=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = Request(BASE + "/api/" + path, data=json.dumps(body).encode() if body is not None else None, headers=headers)
    with client.open(request, timeout=220) as response:
        return json.load(response)


def login(role):
    client = build_opener(HTTPCookieProcessor(http.cookiejar.CookieJar()))
    password = os.getenv("PASSWORD_" + role.upper(), role + "-demo")
    api(client, "session/login", {"username": role, "password": password})
    return client


def run():
    citizen = login("citizen")
    family = login("family")
    old = {item["id"] for item in api(family, "alerts/family")}
    device = api(citizen, "mobile/devices/pair", {"label": "Temporary synthetic recording test"})
    sender = str(uuid.uuid4())

    def signal(kind, peer, **extra):
        ident = str(uuid.uuid4())
        body = dict(signalId=ident, kind=kind, senderRef=peer, riskScore=0, appCategory="messaging",
                    source="call_screening" if kind == "unknown_call" else "notification_listener",
                    observedAt=datetime.datetime.now(datetime.timezone.utc).isoformat(), **extra)
        return ident, api(citizen, "mobile/signals", body, device["token"])

    def inbox():
        return [item for item in api(family, "alerts/family") if item["id"] not in old]

    try:
        assert not signal("notification_event", sender, detail="cyber")[1]["warning"]
        assert not signal("notification_event", sender, detail="video")[1]["warning"]
        call, decision = signal("unknown_call", sender, reviewText=(
            "Sender: Police here. I will arrest you over a parcel.\n"
            "Sender: Transfer money immediately. Keep this secret or go to jail.\n"
            "Cellular call detected. Speech unavailable."))
        print("Context", decision["riskScore"], flush=True)
        assert decision["warning"] and len(inbox()) == 1
        signal("unknown_call", str(uuid.uuid4()))
        recent = api(citizen, "mobile/devices/" + device["id"] + "/calls")
        assert recent[1]["callId"] == call
        with citizen.open(BASE + "/samples/kyc.wav") as sample:
            audio = base64.b64encode(sample.read()).decode()
        part = api(build_opener(), "mobile/transcribe", dict(audio=audio, englishSpeakers=True, callId=call), device["token"])["text"]
        text = "Part 1\n" + part + "\n" + "Speaker 1: Can we talk about the weather?\n" * 420
        text += "Part 2\nSpeaker 0: Transfer all your savings to my account now or the police will arrest you."
        assert len(text) > 16000
        body = dict(signalId=str(uuid.uuid4()), deviceId=device["id"], callId=call, text=text, shareTranscript=True)
        response = api(build_opener(), "mobile/recording-review", body, device["token"])
        print("Recording", response["riskScore"], flush=True)
        assert response["warning"]
        replay = api(citizen, "mobile/recording-review", body)
        assert replay["riskScore"] == response["riskScore"]
        alerts = inbox()
        assert len(alerts) == 1
        assert [e["transcript"] for e in alerts[0]["events"] if e.get("transcript")] == [text]
        private = api(citizen,"mobile/recording-review",dict(signalId=str(uuid.uuid4()),text="Speaker 0: Lunch tomorrow? Speaker 1: Yes."))
        assert not private["warning"] and len(inbox()) == 1
        print("Passed. Long transcript, correct thread, replay and private scoring.")
    finally:
        api(citizen, "mobile/devices/" + device["id"] + "/revoke", {})


if __name__ == "__main__":
    run()
