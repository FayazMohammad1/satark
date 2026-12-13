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

    def signIn(self, body):
        response = self.http.post("/api/session/login", json=body)
        response.raise_for_status()
        return response.json()

    def account(self):
        response = self.http.get("/api/session")
        response.raise_for_status()
        return response.json()

    def signOut(self):
        response = self.http.post("/api/session/logout")
        response.raise_for_status()
        return response.json()

    def contacts(self):
        response = self.http.get("/api/contacts")
        response.raise_for_status()
        return response.json()

    def inviteContact(self, body):
        response = self.http.post("/api/contacts", json=body)
        response.raise_for_status()
        return response.json()

    def acceptContact(self, id):
        response = self.http.post(f"/api/contacts/{id}/accept")
        response.raise_for_status()
        return response.json()

    def revokeContact(self, id):
        response = self.http.post(f"/api/contacts/{id}/revoke")
        response.raise_for_status()
        return response.json()

    def familyAlerts(self):
        response = self.http.get("/api/alerts/family")
        response.raise_for_status()
        return response.json()

    def requestFamilyAlert(self, body):
        response = self.http.post("/api/alerts/family", json=body)
        response.raise_for_status()
        return response.json()

    def acknowledge(self, id):
        response = self.http.post(f"/api/alerts/{id}/ack")
        response.raise_for_status()
        return response.json()

    def checkPayment(self, body):
        response = self.http.post("/api/risk/check-payment", json=body)
        response.raise_for_status()
        return response.json()
