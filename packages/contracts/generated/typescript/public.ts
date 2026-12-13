export type Upload = { kind: "text" | "whatsapp" | "png" | "jpeg" | "wav"; content: string };
export type Message = { message_id: string; sender: string; text: string; ts: string };
export type Entity = { type: "upi" | "phone" | "bank_acct" | "url" | "name"; value: string };
export type Label = { message_id: string; stage: "contact" | "authority" | "fear_or_reward" | "isolation" | "payment_ask"; tactics: Array<"urgency" | "authority" | "fear" | "secrecy" | "too_good_to_be_true" | "otp_or_remote_access_request">; risk_delta: number; entities: Array<Entity>; explanation_en: string; explanation_local: string };
export type ConversationId = { id: string };
export type Frame = { message: Message; label: Label; score: number; intervention: Intervention };
export type Analysis = { id: string; status: string; score: number; stage: "contact" | "authority" | "fear_or_reward" | "isolation" | "payment_ask"; frames: Array<Frame> };
export type Health = { status: string };
export type TelegramUpdate = Record<string, unknown>;
export type Intervention = "none" | "warning" | "high_risk" | "payment_after_isolation";
export type Credentials = { username: string; password: string };
export type Account = { username: string; role: "citizen" | "family" };
export type ContactInput = { username: string };
export type Contact = { id: string; citizen: string; family: string; state: "pending" | "active"; phone: string };
export type FamilyAlert = { id: string; citizen: string; summary: string; created: string; acknowledged: boolean };
export type PaymentInput = { conversationId: string; payee: "new@demo" | "known@demo"; startCooldown: boolean };
export type PaymentCheck = { decision: "allow" | "pause" | "pending"; reason: string; cooldownUntil: string; contacts: Array<Contact> };
export function importChat(body: Upload) {
  return fetch(`/api/conversations/import`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as ConversationId;
  });
}
export function analyze(id: string) {
  return fetch(`/api/conversations/${encodeURIComponent(id)}/analyze`, { method: 'POST' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Analysis;
  });
}
export function stream(id: string) {
  return new EventSource(`/api/conversations/${encodeURIComponent(id)}/stream`);
}
export function health() {
  return fetch(`/api/health`, { method: 'GET' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function telegram(body: TelegramUpdate, secret: string) {
  return fetch(`/webhooks/telegram`, { method: 'POST', headers: {"X-Telegram-Bot-Api-Secret-Token": secret, "Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function signIn(body: Credentials) {
  return fetch(`/api/session/login`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Account;
  });
}
export function account() {
  return fetch(`/api/session`, { method: 'GET' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Account;
  });
}
export function signOut() {
  return fetch(`/api/session/logout`, { method: 'POST' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function contacts() {
  return fetch(`/api/contacts`, { method: 'GET' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Array<Contact>;
  });
}
export function inviteContact(body: ContactInput) {
  return fetch(`/api/contacts`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function acceptContact(id: string) {
  return fetch(`/api/contacts/${encodeURIComponent(id)}/accept`, { method: 'POST' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function revokeContact(id: string) {
  return fetch(`/api/contacts/${encodeURIComponent(id)}/revoke`, { method: 'POST' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function familyAlerts() {
  return fetch(`/api/alerts/family`, { method: 'GET' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Array<FamilyAlert>;
  });
}
export function requestFamilyAlert(body: ConversationId) {
  return fetch(`/api/alerts/family`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function acknowledge(id: string) {
  return fetch(`/api/alerts/${encodeURIComponent(id)}/ack`, { method: 'POST' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function checkPayment(body: PaymentInput) {
  return fetch(`/api/risk/check-payment`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as PaymentCheck;
  });
}
