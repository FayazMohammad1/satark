import type {FamilyAlert} from "../../../../packages/contracts/generated/typescript/public";

function stamp(time:string) {
  return new Date(time).toLocaleString("en-GB", {day:"numeric",month:"short",year:"numeric",hour:"2-digit",minute:"2-digit"});
}

export function latest(alert:FamilyAlert) {
  return Math.max(Date.parse(alert.created),...(alert.events??[]).map(e=>Date.parse(e.time)));
}

function explanation(alert:FamilyAlert) {
  const message=alert.summary;
  if(message.startsWith("Context assessment · ")) {
    const [label,summary]=message.split(/(?<=\/100\.) /,2);
    return (summary || "Review this conversation.")+" Call your contact to verify. "+label.split(" · ").at(-1);
  }
  const score=message.match(/Score (\d+)\/100/i)?.[1];
  if (!score || !/AI assessment|Call review/.test(message)) return message;
  const notes=alert.events?.map(e=>e.note).join(" ")??"";
  let concern="This conversation shows signs of a scam.";
  if (message.includes("impersonation")) {
    concern=notes.includes("cyber cell")
      ? "An unsaved sender may be posing as a cyber cell officer."
      : "The person may be using a false identity to gain trust.";
  } else if (message.includes("coercion")) concern="The person may be using threats to force a quick decision.";
  else if (message.includes("financial exploitation")) concern="Someone may be pressuring your contact to send money.";
  else if (message.includes("deception")) concern="The request may rely on misleading claims.";
  const action=alert.events?.some(e=>e.kind==="app_foreground" && /^(PhonePe|A payment app) opened/.test(e.note))
    ? "A payment app opened. Call before money moves."
    : "Call your contact and verify the request together.";
  const source=message.includes("Call review") ? "Call score" : "Message score";
  return concern+" "+action+" "+source+" "+score+"/100.";
}

export default function SessionThread({alert,busy,markSeen,expanded}:{
  alert:FamilyAlert;busy:boolean;markSeen:()=>void;expanded:boolean;
}) {
  const timeline=[...(alert.events??[])].reverse().sort((a,b)=>Date.parse(b.time)-Date.parse(a.time));
  // Screen observations contribute to the session time and assessment, not separate family updates.
  const entries=timeline.filter(e=>!((e.kind==="notification_event" || e.kind==="screen_share") && e.note.startsWith("WhatsApp screen ·")));
  const chatSummary=entries.length!==timeline.length && alert.summary.startsWith("Context assessment · ");
  const noSummary=entries.some(e=>e.kind==="notification_call") &&
    !entries.some(e=>e.transcript || /^(AI call summary|Citizen’s call summary)/.test(e.note));
  const start=timeline.at(-1)?.time??alert.created;
  return <article className="session-card" data-unread={!alert.acknowledged}>
    <div className="session-heading">
      <time dateTime={start}>Session · {stamp(start)}</time>
      <small>Updated {stamp(new Date(latest(alert)).toISOString())}</small>
    </div>
    <div className="bubble warning">
      <b>{chatSummary?"WhatsApp chat summary":"Satark alert"}</b>
      {entries.some(e=>e.kind==="help") && !alert.acknowledged &&
        <p><strong>Your contact requested a call. Please call them now.</strong></p>}
      <p>{explanation(alert)}</p>
      <div>{alert.acknowledged?<strong>Acknowledged</strong>:<>
        <small>Mark this alert as seen.</small>
        <button disabled={busy} onClick={markSeen}>Acknowledge</button>
      </>}</div>
    </div>
    {!!entries.length&&<details className="activity" open={expanded}>
      <summary>{entries.length} {entries.length===1?"update":"updates"} · Latest first</summary>
      {noSummary&&<p role="status">WhatsApp activity comes from notifications. No call summary has been shared in this session.</p>}
      {entries.map((event,index)=>{
        const call=event.kind.includes("call");
        const payment=event.kind==="app_foreground";
        return <div className={"bubble "+(payment?"payment":call?"call":"message")} key={event.time+event.kind+index}>
          <div><b>{event.kind==="help"?"Call requested":payment?"App activity":call?"Call activity":"Message"}</b>
          <time dateTime={event.time}>{new Date(event.time).toLocaleTimeString()}</time></div>
          <p>{event.note}</p>
          {event.transcript&&<details className="dialogue">
            <summary>{event.note.startsWith("AI call summary") ? "Read automatic transcript" : "Read reviewed transcript"}</summary>
            {event.transcript.split("\n").map((line,i)=>{
              const parts=line.match(/^(Speaker \d+|Caller|Receiver|Citizen|You|Unidentified speaker):\s*(.*)$/i);
              return <p key={i}>{parts?<><b>{parts[1]}</b> {parts[2]}</>:line}</p>;
            })}
          </details>}
        </div>;
      })}
    </details>}
  </article>;
}
