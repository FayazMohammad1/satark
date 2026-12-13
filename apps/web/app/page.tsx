"use client";
import {useEffect, useRef, useState} from "react";
import {analyze, importChat, stream, type Analysis, type Intervention, type Upload} from "../../../packages/contracts/generated/typescript/public";
import corpus from "../../../eval/chats.json";
import {Button} from "../components/button";

const demos = corpus.filter(c => c.demo);
const demoNames = ["Digital arrest","KYC update","Part-time task"];
const stages = ["contact","authority","fear_or_reward","isolation","payment_ask"] as const;
const stageNames = ["Contact","Authority","Fear or reward","Isolation","Payment request"];
const title = (s:string) => stageNames[stages.indexOf(s as typeof stages[number])] || s;
const demoText = (n:number) => demos[n].messages.map(m=>m.text).join("\n");
const warnings: Record<Exclude<Intervention, "none">, {en: string; ta: string}> = {
  warning: {en: "This conversation shows signs of pressure. Pause and check with someone you trust.", ta: "இந்த உரையாடலில் அழுத்தம் கொடுக்கும் அறிகுறிகள் உள்ளன. சற்று நிதானித்து, நீங்கள் நம்பும் ஒருவரிடம் கேளுங்கள்."},
  high_risk: {en: "This conversation is high risk. Speak to someone you trust before sending money.", ta: "இந்த உரையாடலில் ஆபத்து அதிகம். பணம் அனுப்பும் முன் நீங்கள் நம்பும் ஒருவரிடம் பேசுங்கள்."},
  payment_after_isolation: {en: "The sender asked for money after urging secrecy. Pause and speak to someone you trust.", ta: "ரகசியமாக வைத்திருக்கச் சொன்ன பிறகு பணம் கேட்கிறார்கள். சற்று நிதானித்து, நீங்கள் நம்பும் ஒருவரிடம் பேசுங்கள்."},
};
function scrub(text:string) {
  return text.split(/\r?\n/).map(line=>{
    const prefix = line.match(/^\[?\d{1,4}[/.\-]\d{1,2}[/.\-]\d{1,4},?\s+\d{1,2}:\d{2}(?::\d{2})?(?:\s*[ap]m)?\]?\s*(?:-\s*)?(?=[^:]{1,80}:)/i)?.[0] || "";
    return prefix + line.slice(prefix.length).replace(/\p{Nd}(?:[\s.-]*\p{Nd})*/gu,"[redacted]");
  }).join("\n");
}

export default function Shield() {
  const [tab,setTab]=useState<"demo"|"paste"|"file">("demo");
  const [selected,select]=useState(0), [paste,setPaste]=useState(""), [file,setFile]=useState<File|null>(null);
  const [state,setState]=useState<Analysis|null>(null), [busy,setBusy]=useState(false), [error,setError]=useState("");
  const [visible,setVisible]=useState(0);
  const [lang,setLang]=useState<"en"|"ta">("en");
  const feed=useRef<EventSource|null>(null);
  function watch(id:string) {
    feed.current?.close();
    const source=stream(id);
    feed.current=source;
    source.onmessage=event=>{
      const next:Analysis=JSON.parse(event.data);
      setState(next);
      if(next.status==="complete"){source.close();setBusy(false);}
    };
    source.onerror=()=>{if(source.readyState!==EventSource.CLOSED) setError("Live updates interrupted. Reconnecting…");};
    source.addEventListener("open",()=>setError(""));
  }
  useEffect(()=>{
    const id=new URLSearchParams(location.search).get("conversation");
    if(id && /^[0-9a-f-]{36}$/i.test(id)) watch(id);
    return ()=>feed.current?.close();
  },[]);
  const available=state?.frames.length || 0;
  useEffect(()=>{
    if(visible>=available) return;
    const timer=window.setTimeout(()=>setVisible(n=>Math.min(n+1,available)), visible===0?0:360);
    return ()=>window.clearTimeout(timer);
  },[available,visible]);
  async function submit() {
    feed.current?.close();setBusy(true);setError("");setState(null);setVisible(0);
    try {
      let upload:Upload={kind:"text",content:scrub(tab==="demo"?demoText(selected):paste)};
      if(tab==="file" && file) {
        if(file.size>6000000) throw Error("Choose a file smaller than 6 MB.");
        if(file.name.toLowerCase().endsWith(".txt")) upload={kind:"whatsapp",content:scrub(await file.text())};
        else {
          const ext=file.name.split(".").pop()?.toLowerCase();
          if(!ext || !["wav","png","jpg","jpeg"].includes(ext)) throw Error("Choose a TXT, PNG, JPEG or WAV file.");
          const binary=await file.arrayBuffer();
          const digest=Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",binary)),b=>b.toString(16).padStart(2,"0")).join("");
          const manifest:Record<string,string>=await (await fetch("/samples/manifest.json")).json();
          if(!Object.hasOwn(manifest,digest)) throw Error("Choose a reviewed synthetic screenshot or recording from the links below.");
          const content=await new Promise<string>((resolve,reject)=>{
            const reader=new FileReader();
            reader.onload=()=>resolve(String(reader.result).split(",")[1]);reader.onerror=()=>reject(Error("File could not be opened."));
            reader.readAsDataURL(file);
          });
          upload={kind:ext==="wav"?"wav":ext==="png"?"png":"jpeg",content};
        }
      }
      const {id}=await importChat(upload);
      history.replaceState(null,"","?conversation="+id);
      watch(id);
      const result=await analyze(id);
      // The response also recovers the final snapshot if the stream disconnects.
      setState(result);feed.current?.close();setBusy(false);setError("");
    } catch(e) {
      feed.current?.close();setBusy(false);
      setError(e instanceof Error?e.message:"Analysis failed. Try again.");
    }
  }
  const frames=(state?.frames || []).slice(0,visible);
  const latest=frames.at(-1), score=latest?.score ?? 0;
  return <><header><div className="wrap brand"><span className="mark" aria-hidden="true">S</span>Satark<span className="divider"/><span className="product">Conversation Shield</span></div></header>
    <main className="wrap"><div className="intro"><div className="eyebrow"><i/> CONVERSATION SHIELD</div><h1>Conversation review</h1>
      <p>Follow how a conversation changes, one message at a time.</p></div>
    <div className="layout"><aside><section className="panel input"><h2>Chat source</h2>
      <div className="tabs">{(["demo","paste","file"] as const).map(t=><Button key={t} aria-pressed={tab===t} disabled={busy} onClick={()=>setTab(t)}>{t==="demo"?"Demo":t==="paste"?"Paste text":"Upload"}</Button>)}</div>
      {tab==="demo"?<fieldset disabled={busy}><legend>Synthetic conversations</legend>{demoNames.map((n,i)=><label className="choice" key={n}>
        <input type="radio" name="chat" checked={i===selected} onChange={()=>select(i)}/><span>{n}</span></label>)}</fieldset>:
       tab==="paste"?<label>Synthetic transcript<textarea value={paste} onChange={e=>setPaste(e.target.value)} maxLength={64000} placeholder="Paste one message per line"/></label>:
       <><label>Chat export or reviewed media<input type="file" accept=".txt,.png,.jpeg,.jpg,.wav" onChange={e=>setFile(e.target.files?.[0]||null)}/></label>
       <small>Download a synthetic <a href="/samples/kyc.png" download>screenshot</a> or <a href="/samples/kyc.wav" download>recording</a>. Audio requires Whisper credentials.</small></>}
      <Button className="primary" disabled={busy || (tab==="paste"&&!paste.trim()) || (tab==="file"&&!file)} onClick={submit}>{busy?"Analysing…":"Analyse conversation"}<span aria-hidden="true">→</span></Button>
      {error&&<p role="alert">{error}</p>}</section>
      <section className="risk panel"><h2>Risk meter</h2><div className="score" aria-live="polite">{state?score:"—"}<small>/ 100</small></div>
      <meter aria-label="Conversation risk" min={0} max={100} value={score}/><p>{latest?title(latest.label.stage):"Waiting for analysis"}</p>
      {latest?.intervention && latest.intervention !== "none" &&
        <div className="warning" role="status" lang={lang}>{warnings[latest.intervention][lang]}</div>}
      {state?.status==="complete" && <p><a href={"/mock-upi?conversation="+state.id}>Check a mock UPI payment</a></p>}
      </section></aside>
      <section className="panel timeline"><div className="head"><h2>Stage timeline</h2><select aria-label="Explanation language" value={lang} onChange={e=>setLang(e.target.value as "en"|"ta")}><option value="en">English</option><option value="ta">தமிழ்</option></select></div>
      {frames.length===0?<div className="preview"><h3>{tab==="demo"?demoNames[selected]:"Conversation stages"}</h3><p>{tab==="demo"?"Message preview":"Analyse a synthetic chat to see its timeline."}</p>
      {tab==="demo"&&demos[selected].messages.map((m,i)=><div className="line" key={i}><span className="dot"/><blockquote>{m.text}</blockquote></div>)}</div>:
      <ol>{frames.map(({message,label,score:s},i)=><li key={message.message_id}><div className="row"><strong>{title(label.stage)}</strong><span className="points">{s} / 100</span></div>
        <small>{message.sender==="user"?"You":"Sender"} · Message {i+1}{message.ts&&" · "+message.ts}</small><blockquote>{message.text}</blockquote>
        <p lang={lang}>{lang==="en"?label.explanation_en:label.explanation_local}</p>{label.tactics.map(t=><span className="tag" key={t}>{t.replaceAll("_"," ")}</span>)}</li>)}</ol>}</section>
    </div></main></>;
}
