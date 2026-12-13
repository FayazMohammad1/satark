import json
import logging


class JsonFormatter(logging.Formatter):
    def format(self, record):
        event = {"level": record.levelname, "message": record.getMessage()}
        for field in ("request_id", "path", "status"):
            if hasattr(record, field):
                event[field] = getattr(record, field)
        return json.dumps(event, ensure_ascii=False)
