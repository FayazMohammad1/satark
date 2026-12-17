export type Upload = { kind: "text" | "whatsapp" | "png" | "jpeg" | "wav"; content: string };
export type Message = { message_id: string; sender: string; text: string; ts: string };
export type Entity = { type: "upi" | "phone" | "bank_acct" | "url" | "name"; value: string };
export type Label = { message_id: string; stage: "contact" | "authority" | "fear_or_reward" | "isolation" | "payment_ask"; tactics: Array<"urgency" | "authority" | "fear" | "secrecy" | "too_good_to_be_true" | "otp_or_remote_access_request">; risk_delta: number; entities: Array<Entity>; explanation_en: string; explanation_local: string };
export type Messages = { messages: Array<Message> };
export type Labels = { labels: Array<Label> };
export type Health = { status: string };
export type ReviewText = { text: string };
export type ReviewAudio = { audio: string; englishSpeakers: boolean };
export type RiskVerdict = { score: number; reason: string; summary: string };
export function normalize(body: Upload) {
  return fetch(`/internal/normalize`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Messages;
  });
}
export function label(body: Messages) {
  return fetch(`/internal/label`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Labels;
  });
}
export function health() {
  return fetch(`/internal/health`, { method: 'GET' }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as Health;
  });
}
export function assessRisk(body: ReviewText) {
  return fetch(`/internal/assess`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as RiskVerdict;
  });
}
export function transcribeClip(body: ReviewAudio) {
  return fetch(`/internal/transcribe`, { method: 'POST', headers: {"Content-Type":"application/json"}, body: JSON.stringify(body) }).then(async response => {
    if (!response.ok) throw new Error('Request failed (' + response.status + ')');
    return await response.json() as ReviewText;
  });
}
