"use client";
import {useCallback,useEffect,useState} from "react";
import {acceptContact,acknowledge,contacts,familyAlerts,inviteContact,revokeContact,type Contact,type FamilyAlert} from "../../../../packages/contracts/generated/typescript/public";
import "./inbox.css";
import SessionThread,{latest} from "./SessionThread";
import {Banner} from "../../components/identity";
import {useAccount} from "../../components/session";

export default function Family() {
  const [selected,setSelected]=useState("");
  const actor=useAccount(), isFamily=actor.role==="family";
  const [target,setTarget]=useState("family"), [circle,setCircle]=useState<Contact[]>([]);
  const [alerts,setAlerts]=useState<FamilyAlert[]>([]),[error,setError]=useState(""),[busy,setBusy]=useState(false);
  const refresh=useCallback(async()=>{
    const [members,inbox]=await Promise.all([contacts(),isFamily?familyAlerts():Promise.resolve([])]);
    setCircle(members);setAlerts([...inbox].sort((a,b)=>latest(b)-latest(a)));setError("");
  },[isFamily]);
  useEffect(()=>{
    const poll=()=>refresh().catch(()=>{setCircle([]);setAlerts([]);setError("Could not load your circle. Check your connection or sign in again.");});
    void poll();const timer=setInterval(poll,15000);return ()=>clearInterval(timer);
  },[refresh]);
  async function act(operation:Promise<unknown>) {
    setBusy(true);try {await operation;await refresh();}catch(e){setError(e instanceof Error?e.message:"Request failed.");}finally{setBusy(false);}
  }
  const active=circle.filter(c=>c.state==="active");
  const current=active.find(c=>c.id===selected) ?? active.find(c=>c.citizen===alerts[0]?.citizen) ?? active[0];
  const thread=alerts.filter(a=>a.citizen===current?.citizen);
  const unread=alerts.filter(alert=>!alert.acknowledged).length;
  if (isFamily) return <main className="wrap inbox">
    <Banner title="Family dashboard" description={unread ? unread+" "+(unread===1?"alert needs":"alerts need")+" your attention." : "No alerts waiting for acknowledgement."}>
      <button disabled={busy} onClick={()=>act(refresh())}>Refresh alerts</button>
    </Banner>
    {error&&<p role="alert">{error}</p>}
    {circle.filter(c=>c.state==="pending").map(c=><section className="invite" key={c.id}>
      <h2>{c.citizen} invited you to their Trusted Circle</h2>
      <p>Accept to see risk alerts, activity timelines and shared call summaries and approved transcripts. Your configured phone number will be visible to {c.citizen}.</p>
      <button disabled={busy} onClick={()=>act(acceptContact(c.id))}>Accept invitation</button>
      <button disabled={busy} onClick={()=>act(revokeContact(c.id))}>Cancel invitation</button>
    </section>)}
    <div className="inbox-frame">
      <aside><h2>Trusted Circle</h2>
        {active.length===0&&<p>Accepted invitations will appear here.</p>}
        {active.map(c=>{
          const items=alerts.filter(a=>a.citizen===c.citizen);
          const count=items.filter(a=>!a.acknowledged).length;
          return <button key={c.id} className="contact" aria-pressed={c.id===current?.id} onClick={()=>setSelected(c.id)}>
            <span className="avatar">{c.citizen.slice(0,1).toUpperCase()}</span>
            <span><b>{c.citizen}</b><small>{items.length?new Date(latest(items[0])).toLocaleString():"No alerts yet"}</small></span>
            {count>0&&<span className="unread">{count}</span>}
          </button>;
        })}
      </aside>
      <section className="thread">
        <div className="thread-top"><div><h2>{current?.citizen ?? "Family alerts"}</h2>
          <small className="sync">Updates every 15 seconds</small></div>
          {current&&<button disabled={busy} onClick={()=>act(revokeContact(current.id))}>Revoke consent</button>}
        </div>
        <div className="history" aria-live="polite">
          {!thread.length&&<p className="empty">No alerts for your active contacts.</p>}
          {thread.map((alert,index)=><SessionThread key={alert.id} alert={alert} expanded={index===0}
            busy={busy} markSeen={()=>act(acknowledge(alert.id))}/>)}
        </div>
      </section>
    </div>
  </main>;
  return <main className="wrap phase"><Banner title="Trusted Circle" description="Choose up to three people to receive your high-risk alerts."/>
    <section className="panel"><h2>Your trusted contacts</h2>
      <form onSubmit={e=>{e.preventDefault();void act(inviteContact({username:target}));}}>
        <label>Family account<select value={target} onChange={e=>setTarget(e.target.value)}>
          {["family","family2","family3","family4"].map(f=><option key={f}>{f}</option>)}</select></label>
        <button disabled={busy||circle.length>=3}>Invite contact</button>
      </form>
      {circle.length===0&&<p>Invite up to three family members. Each person must accept.</p>}
      {circle.map(c=><article key={c.id}><strong>{c.family}</strong> · {c.state}
        <button disabled={busy} onClick={()=>act(revokeContact(c.id))}>{c.state==="pending"?"Cancel invitation":"Revoke consent"}</button>
      </article>)}
    </section>{error&&<p role="alert">{error}</p>}
  </main>;
}
