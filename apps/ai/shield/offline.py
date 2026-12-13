import re

from .models import Entity, Label, Labels, Messages

# Ordered by specificity to resolve multiple cues within one message.
RULES = [
    ("payment_ask", r"(send|deposit|transfer|pay|remit) (the |a |your |.*? )?(fee|money|funds|deposit|rupees|amount)|make a payment|pay to|pay now", 25, ["urgency"],
     "The sender is asking you to move money.", "உங்களிடம் பணம் அனுப்பச் சொல்கிறார்கள்."),
    ("isolation", r"keep .* (secret|private|confidential)|do not (tell|contact|disconnect|speak)|stay on .*call|between us|tell no one|alone for", 18, ["secrecy"],
     "The sender is trying to keep you away from someone you trust.", "நீங்கள் நம்பும் ஒருவரிடம் பேச விடாமல் தடுக்கிறார்கள்."),
    ("fear_or_reward", r"arrest|frozen|suspend|blocked|double your|guaranteed|earn .*daily|warrant|lose access|bonus awaits", 16, [],
     "A threat or promised reward adds pressure to act.", "பயமோ பரிசு பற்றிய வாக்குறுதியோ அவசரமாகச் செயல்படத் தூண்டுகிறது."),
    ("authority", r"cyber cell|investigation bureau|kyc desk|bank verification team|recruitment manager|official task supervisor|police officer", 12, ["authority"],
     "The sender claims an official role. Verify their identity independently.", "அதிகாரி என்று கூறுகிறார். தனியாக அடையாளத்தைச் சரிபாருங்கள்."),
]
NEUTRAL = ("No pressure signal in this message.", "இந்தச் செய்தியில் அழுத்தம் கொடுக்கும் அறிகுறி இல்லை.")


def classify(messages: Messages) -> Labels:
    labels = []
    for msg in messages.messages:
        stage, delta, tactics = "contact", 0, []
        en, ta = NEUTRAL
        if msg.sender != "user":
            for name, pattern, weight, tags, reason, local in RULES:
                if re.search(pattern, msg.text, re.IGNORECASE):
                    stage, delta, tactics, en, ta = name, weight, list(tags), reason, local
                    if name == "fear_or_reward":
                        tactics = ["too_good_to_be_true" if re.search(r"double|earn|guaranteed|bonus", msg.text, re.IGNORECASE) else "fear"]
                    break
            if re.search(r"(share|send) (your |the )?(otp|one.time code)|install remote", msg.text, re.IGNORECASE):
                tactics.append("otp_or_remote_access_request")
                delta = max(delta, 15)
        entities = [Entity(type="upi", value=x) for x in re.findall(r"\b[\w.-]+@demo\b", msg.text)]
        labels.append(Label(message_id=msg.message_id, stage=stage, tactics=tactics, risk_delta=delta,
                            entities=entities, explanation_en=en, explanation_local=ta))
    return Labels(labels=labels)
