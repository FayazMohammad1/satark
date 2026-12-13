export type Upload = { kind: "text" | "whatsapp" | "png" | "jpeg" | "wav"; content: string };
export type Message = { message_id: string; sender: string; text: string; ts: string };
export type Entity = { type: "upi" | "phone" | "bank_acct" | "url" | "name"; value: string };
export type Label = { message_id: string; stage: "contact" | "authority" | "fear_or_reward" | "isolation" | "payment_ask"; tactics: Array<"urgency" | "authority" | "fear" | "secrecy" | "too_good_to_be_true" | "otp_or_remote_access_request">; risk_delta: number; entities: Array<Entity>; explanation_en: string; explanation_local: string };
export type ConversationId = { id: string };
export type Frame = { message: Message; label: Label; score: number };
export type Analysis = { id: string; status: string; score: number; stage: "contact" | "authority" | "fear_or_reward" | "isolation" | "payment_ask"; frames: Array<Frame> };
export type Health = { status: string };
export type TelegramUpdate = Record<string, unknown>;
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
