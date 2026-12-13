import hashlib
import math
import os
import re
from functools import lru_cache

PATTERNS = {
    "digital_arrest": "A cyber cell officer claims a warrant, demands secrecy and asks for a verification transfer.",
    "kyc": "A bank KYC desk threatens a frozen account and demands a verification fee.",
    "task": "A recruitment manager promises guaranteed daily rewards and requests a deposit.",
    "courier": "A parcel officer threatens arrest over a package, then requests funds.",
    "investment": "An adviser promises to double your money and requests a private payment.",
}


def vector(text):
    values = [0] * 128
    for word in re.findall(r"\w+", text.lower()):
        idx = int.from_bytes(hashlib.sha256(word.encode()).digest()[:2], "big") % len(values)
        values[idx] += 1
    norm = math.sqrt(sum(v*v for v in values)) or 1
    return "[" + ",".join(str(round(v / norm, 6)) for v in values) + "]"


@lru_cache(maxsize=1)
def engine():
    from sqlalchemy import create_engine
    return create_engine(os.environ["DATABASE_URL"], pool_pre_ping=True)


def retrieve(text):
    from sqlalchemy import text as sql
    with engine().connect() as db:
        return list(db.execute(sql("SELECT script_text FROM ai.scam_patterns ORDER BY embedding <=> CAST(:v AS vector), id LIMIT 3"),
                               {"v": vector(text)}).scalars())
