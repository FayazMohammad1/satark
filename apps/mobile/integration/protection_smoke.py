"""Local demo accounts only. No external AI or telephony calls."""
import datetime
import uuid
from urllib.error import HTTPError
from recording_smoke import api, login


def run():
    citizen, family = login("citizen"), login("family")
    old = {item["id"] for item in api(family, "alerts/family")}
    device = api(citizen, "mobile/devices/pair", {"label": "Temporary protection test"})
    sender = str(uuid.uuid4())
    start = datetime.datetime.now(datetime.timezone.utc) - datetime.timedelta(seconds=10)

    def observe(offset, kind, channel, category, detail, cues=None):
        body = dict(signalId=str(uuid.uuid4()), kind=kind, source=channel, appCategory=category,
                    detail=detail, riskScore=0, observedAt=(start + datetime.timedelta(seconds=offset)).isoformat())
        if cues is not None:
            body.update(senderRef=sender, cues=cues)
        else:
            body.update(contextSender=sender)
        result = api(citizen, "mobile/signals", body, device["token"])
        return body["signalId"], result["warning"]

    def alert():
        current = [item for item in api(family, "alerts/family") if item["id"] not in old]
        assert len(current) == 1
        return current[0]

    try:
        assert not observe(1, "notification_event", "notification_listener", "messaging",
                           "sms,secret,suspect", ["authority", "isolation"])[1]
        try:
            observe(2, "notification_event", "manual", "messaging", "wa,screen", [])
            raise AssertionError("SMS alone should never authorize a WhatsApp screen turn")
        except HTTPError as failure:
            assert failure.code == 409
        signal, warned = observe(2, "notification_event", "notification_listener", "messaging",
                                 "wa,access", ["payment_ask", "fear_or_reward"])
        assert warned
        observe(3, "verification_event", "notification_listener", "other", "")
        observe(4, "app_foreground", "usage_access", "other", "remote")
        observe(5, "app_foreground", "usage_access", "payment", "phonepe")
        observe(6, "notification_event", "manual", "messaging", "wa,screen,access", [])
        observe(7, "notification_event", "manual", "messaging", "wa,screen", ["reply"])
        item = alert()
        notes = " ".join(e["note"] for e in item["events"])
        for expected in ("SMS", "WhatsApp", "sensitive information", "verification message",
                         "remote support", "PhonePe", "misleading link", "WhatsApp screen", "apparent citizen reply"):
            assert expected in notes, expected
        api(family, "alerts/" + item["id"] + "/ack", {})
        for choice in ("genuine", "family", "family"):
            api(citizen, "mobile/feedback", {"signalId": signal, "choice": choice}, device["token"])
            result = alert()
            assert result["acknowledged"] == (choice == "genuine")
            assert sum(e["kind"] == "help" for e in result["events"]) == int(choice == "family")
        print("Passed. Same thread, contextual notes, private feedback and idempotent callback.")
    finally:
        api(citizen, "mobile/devices/" + device["id"] + "/revoke", {})


if __name__ == "__main__":
    run()
