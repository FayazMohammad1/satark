from alembic import op
from sqlalchemy import text

from shield.retrieval import PATTERNS, vector

revision = "001"
down_revision = None


def upgrade():
    op.execute("""CREATE TABLE ai.scam_patterns (id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
               scam_type text NOT NULL, script_text text NOT NULL, embedding vector(128) NOT NULL)""")
    for kind, script in PATTERNS.items():
        op.get_bind().execute(text("INSERT INTO ai.scam_patterns(scam_type,script_text,embedding) VALUES (:k,:s,CAST(:v AS vector))"),
                              {"k": kind, "s": script, "v": vector(script)})


def downgrade():
    op.execute("DROP TABLE ai.scam_patterns")
