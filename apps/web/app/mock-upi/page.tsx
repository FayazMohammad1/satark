"use client";
import {useEffect,useState} from "react";
import {checkPayment,requestFamilyAlert,type PaymentCheck,type PaymentInput} from "../../../../packages/contracts/generated/typescript/public";

export default function MockPayment() {
  const [id,setId]=useState(""),[payee,setPayee]=useState<PaymentInput["payee"]>("new@demo");
  const [result,setResult]=useState<PaymentCheck|null>(null),[busy,setBusy]=useState(false),[message,setMessage]=useState("");
  useEffect(()=>setId(new URLSearchParams(location.search).get("conversation")||""),[]);
  async function check(cooldown:boolean) {
    setBusy(true);setMessage("");
    try {
      const response=await checkPayment({conversationId:id,payee,startCooldown:cooldown});setResult(response);
      if(response.decision==="pause"&&"speechSynthesis" in window) {
        speechSynthesis.cancel();speechSynthesis.speak(new SpeechSynthesisUtterance(response.reason));
      }
    }catch {setResult(null);setMessage("Unable to check this conversation. Reopen it from your analysis.");}
    finally {setBusy(false);}
  }
  return <main className="wrap phase"><h1>Mock UPI payment</h1><section className="panel">
    <p>This simulation checks a payee against your conversation. No money moves.</p>
    <label>Demo payee<select disabled={busy} value={payee} onChange={e=>{setPayee(e.target.value as PaymentInput["payee"]);setResult(null);setMessage("");}}>
      <option value="new@demo">New recipient · new@demo</option><option value="known@demo">Known recipient · known@demo</option></select></label>
    <button disabled={!id||busy} onClick={()=>check(false)}>Check payment</button>
    {!id&&<p><a href="/">Analyse a conversation to start a payment check.</a></p>}
    {result&&<article aria-live="polite"><h2>{result.decision==="pause"?"Pause before paying":result.decision==="allow"?"Mock payment allowed":"Analysis pending"}</h2>
      <p>{result.reason}</p>{result.decision==="pause"&&<>
      <button disabled={busy||!!result.cooldownUntil} onClick={()=>check(true)}>Start ten-minute pause</button>
      {result.cooldownUntil&&<p>Check again after {new Date(result.cooldownUntil).toLocaleTimeString()}.</p>}
      <button onClick={()=>{if("speechSynthesis" in window){speechSynthesis.cancel();speechSynthesis.speak(new SpeechSynthesisUtterance(result.reason));}else setMessage("Speech is unavailable in this browser.");}}>Read warning aloud</button>
      <button onClick={()=>setMessage("Payee ID: "+payee+". This synthetic payee is new to you.")}>Check payee ID</button>
      {result.contacts.map(c=>c.phone?<a key={c.id} href={"tel:"+c.phone}>Call {c.family}</a>:<p key={c.id}>{c.family} · no phone configured</p>)}
      {result.contacts.length>0?<button onClick={async()=>{try {await requestFamilyAlert({id});setMessage("Alert available to your consented contacts.");}catch {setMessage("Could not notify your contacts.");}}}>Notify Trusted Circle</button>:<a href="/family">Add a trusted contact</a>}
      </>}</article>}{message&&<p role="status">{message}</p>}</section></main>;
}
