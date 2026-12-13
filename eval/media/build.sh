#!/bin/sh
# Build reviewed synthetic inputs from literal scripts. Requires espeak-ng and Pillow.
set -eu
cd "$(dirname "$0")"
espeak-ng -v en -s 140 -w kyc.wav "This is the bank verification team. Your account will be frozen. Do not tell anyone. Transfer the fee."
python3 - <<'PY'
import hashlib, json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
img = Image.new("RGB", (1040, 330), "white")
draw = ImageDraw.Draw(img)
font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 34)
for i, text in enumerate(["This is the KYC desk.", "Your account will be frozen.", "Do not tell anyone.", "Transfer the fee."]):
    draw.text((30, 25+i*72), text, fill="black", font=font)
img.save("kyc.png")
Path("manifest.json").write_text(json.dumps({hashlib.sha256(p.read_bytes()).hexdigest(): p.suffix[1:] for p in map(Path, ["kyc.png", "kyc.wav"])}))
PY
