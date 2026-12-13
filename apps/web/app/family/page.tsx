"use client";
import {useCallback,useEffect,useState} from "react";
import {acceptContact,acknowledge,contacts,familyAlerts,inviteContact,revokeContact,type Contact,type FamilyAlert} from "../../../../packages/contracts/generated/typescript/public";
import {useAccount} from "../../components/session";

export default function Family() {
  const actor=useAccount(), isFamily=actor.role==="family";
  const [target,setTarget]=useState("family"), [circle,setCircle]=useState<Contact[]>([]);
  const [alerts,setAlerts]=useState<FamilyAlert[]>([]),[error,setError]=useState(""),[busy,setBusy]=useState(false);
  const refresh=useCallback(async()=>{
    const [members,inbox]=await Promise.all([contacts(),isFamily?familyAlerts():Promise.resolve([])]);
    setCircle(members);setAlerts(inbox);setError("");
  },[isFamily]);
  useEffect(()=>{
    const poll=()=>refresh().catch(()=>{setCircle([]);setAlerts([]);setError("Could not load your circle. Check your connection or sign in again.");});
    void poll();const timer=setInterval(poll,15000);return ()=>clearInterval(timer);
  },[refresh]);
  async function act(operation:Promise<unknown>) {
    setBusy(true);try {await operation;await refresh();}catch(e){setError(e instanceof Error?e.message:"Request failed.");}finally{setBusy(false);}
  }
  return <main className="wrap phase"><h1>{isFamily?"Family dashboard":"Trusted Circle"}</h1><section className="panel">
    <h2>{isFamily?"Consent requests":"Your trusted contacts"}</h2>
    {!isFamily&&<form onSubmit={e=>{e.preventDefault();void act(inviteContact({username:target}));}}>
      <label>Family account<select value={target} onChange={e=>setTarget(e.target.value)}>
        {["family","family2","family3","family4"].map(f=><option key={f}>{f}</option>)}</select></label>
      <button disabled={busy||circle.length>=3}>Invite contact</button></form>}
    {isFamily&&<p>Accept to receive risk summaries in this inbox and through any delivery channels configured for your account. Your configured phone number will be visible to this citizen. You can revoke consent at any time.</p>}
    {circle.length===0&&<p>{isFamily?"No current invitations.":"Invite up to three family members. Each person must accept."}</p>}
    {circle.map(c=><article key={c.id}><strong>{isFamily?c.citizen:c.family}</strong> · {c.state}
      {isFamily&&c.state==="pending"&&<button disabled={busy} onClick={()=>act(acceptContact(c.id))}>Accept invitation</button>}
      <button disabled={busy} onClick={()=>act(revokeContact(c.id))}>{c.state==="pending"?"Cancel invitation":"Revoke consent"}</button></article>)}
    </section>{isFamily&&<section className="panel"><h2>Family alerts</h2><button onClick={()=>act(refresh())}>Refresh alerts</button>
    {alerts.length===0&&<p>No alerts for your active contacts.</p>}
    {alerts.map(a=><article key={a.id}><h3>{a.citizen}</h3><time dateTime={a.created}>{new Date(a.created).toLocaleString()}</time>
      <p>{a.summary}</p>{a.acknowledged?<strong>Acknowledged</strong>:<button disabled={busy} onClick={()=>act(acknowledge(a.id))}>Acknowledge</button>}</article>)}</section>}
    {error&&<p role="alert">{error}</p>}</main>;
}
