import httpx

class PublicApi:
    def __init__(self, http: httpx.Client):
        self.http = http

    def importChat(self, body):
        response = self.http.post("/api/conversations/import", json=body)
        response.raise_for_status()
        return response.json()

    def analyze(self, id):
        response = self.http.post(f"/api/conversations/{id}/analyze")
        response.raise_for_status()
        return response.json()

    def stream(self, id):
        return self.http.stream("GET", f"/api/conversations/{id}/stream")

    def health(self):
        response = self.http.get("/api/health")
        response.raise_for_status()
        return response.json()

    def telegram(self, body):
        response = self.http.post("/webhooks/telegram", json=body)
        response.raise_for_status()
        return response.json()
