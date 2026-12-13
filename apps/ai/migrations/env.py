from alembic import context
from shield.retrieval import engine

with engine().begin() as conn:
    context.configure(connection=conn, version_table_schema="ai")
    context.run_migrations()
