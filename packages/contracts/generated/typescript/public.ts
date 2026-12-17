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
export type FamilyAlert = { id: string; citizen: string; summary: string; created: string; acknowledged: boolean; events: Array<ActivityEntry> };
export type PaymentInput = { conversationId: string; payee: "new@demo" | "known@demo"; startCooldown: boolean };
export type PaymentCheck = { decision: "allow" | "pause" | "pending"; reason: string; cooldownUntil: string; contacts: Array<Contact> };
export type PairingInput = { label: string };
export type DevicePairing = { id: string; label: string; token: string };
export type DeviceSignal = { signalId: string; kind: "unknown_call" | "call_state" | "notification_call" | "app_foreground" | "screen_share" | "notification_event" | "verification_event"; source: "call_screening" | "notification_listener" | "usage_access" | "manual"; observedAt: string; riskScore: number; appCategory: "unknown" | "messaging" | "payment" | "other"; senderRef: string; cues: Array<"authority" | "fear_or_reward" | "isolation" | "payment_ask" | "reply" | "reply_intent" | "reply_declined">; reviewText: string; reply: boolean; detail: string; contextSender: string };
export type MobileDecision = { status: string; riskScore: number; warning: boolean; reason: string };
export type ReviewText = { text: string };
export type ReviewAudio = { audio: string; callId: string; englishSpeakers: boolean };
export type RiskVerdict = { score: number; reason: string; summary: string };
export type ActivityEntry = { time: string; kind: string; note: string; transcript: string };
export type CallReview = { deviceId: string; signalId: string; text: string; summary: string; shareTranscript: boolean };
export type CallClip = { callId: string; audio: string; diagnostics: boolean };
export type CallDecision = { status: string; riskScore: number; warning: boolean; reason: string; preview: { transcript: string; summary: string; scoringStarted: string; transcriptionStarted: string; scoringFinished: string } };
export type RecordingReview = { deviceId: string; callId: string; signalId: string; text: string; shareTranscript: boolean };
export type RecordingResult = { riskScore: number; warning: boolean; reason: string; summary: string };
export type RecentCall = { callId: string; time: string; kind: string };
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
export function pairMobileDevice(body: PairingInput) {
  return fetch(`/api/mobile/devices/pair`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as DevicePairing;
  });
}
export function revokeMobileDevice(id: string) {
  return fetch(`/api/mobile/devices/${encodeURIComponent(id)}/revoke`, { method: 'POST' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function mobileFeedback(body: { signalId: string; choice: "scam" | "known" | "genuine" | "unsure" | "family" }) {
  return fetch(`/api/mobile/feedback`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as { status: string };
  });
}
export function ingestMobileSignal(body: DeviceSignal) {
  return fetch(`/api/mobile/signals`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as MobileDecision;
  });
}
export function assessRisk(body: ReviewText) {
  return fetch(`/api/mobile/assess`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as RiskVerdict;
  });
}
export function transcribeClip(body: ReviewAudio) {
  return fetch(`/api/mobile/transcribe`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as ReviewText;
  });
}
export function reviewCall(body: CallReview) {
  return fetch(`/api/mobile/review-call`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as MobileDecision;
  });
}
export function analyseCallClip(body: CallClip) {
  return fetch(`/api/mobile/call-clip`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as CallDecision;
  });
}
export function reviewRecording(body: RecordingReview) {
  return fetch(`/api/mobile/recording-review`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as RecordingResult;
  });
}
export function recentCalls(id: string) {
  return fetch(`/api/mobile/devices/${encodeURIComponent(id)}/calls`, { method: 'GET' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Array<RecentCall>;
  });
}
