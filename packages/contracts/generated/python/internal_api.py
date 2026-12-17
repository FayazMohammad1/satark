import httpx

class InternalApi:
    def __init__(self, http: httpx.Client):
        self.http = http

    def normalize(self, body):
        response = self.http.post("/internal/normalize", json=body)
        response.raise_for_status()
        return response.json()

    def label(self, body):
        response = self.http.post("/internal/label", json=body)
        response.raise_for_status()
        return response.json()

    def health(self):
        response = self.http.get("/internal/health")
        response.raise_for_status()
        return response.json()

    def assessRisk(self, body):
        response = self.http.post("/internal/assess", json=body)
        response.raise_for_status()
        return response.json()

    def transcribeClip(self, body):
        response = self.http.post("/internal/transcribe", json=body)
        response.raise_for_status()
        return response.json()
