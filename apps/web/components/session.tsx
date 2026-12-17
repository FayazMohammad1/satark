"use client";
import {Mark} from "./identity";
import {createContext, useContext, useEffect, useState, type FormEvent, type ReactNode} from "react";
import {account, signIn, signOut, type Account} from "../../../packages/contracts/generated/typescript/public";

const Current = createContext<Account | null>(null);
export function useAccount() { return useContext(Current)!; }

export function SessionGate({children}:{children:ReactNode}) {
  const [actor,setActor]=useState<Account|null>(null), [loading,setLoading]=useState(true);
  const [username,setUsername]=useState("citizen"), [password,setPassword]=useState(""), [error,setError]=useState("");
  const path=typeof window==="undefined"?"":window.location.pathname;
  useEffect(()=>{account().then(setActor).catch(()=>setActor(null)).finally(()=>setLoading(false));},[]);
  async function login(event:FormEvent) {
    event.preventDefault(); setError("");
    try {const who=await signIn({username,password});setPassword("");setActor(who);}
    catch {setError("Sign-in failed. Check your account and password.");}
  }
  useEffect(()=>{
    if(actor?.role==="family" && path!=="/family") location.replace("/family");
  },[actor,path]);
  if(loading) return <main className="wrap"><p>Opening Satark…</p></main>;
  if(!actor) return <main className="wrap phase login"><section className="login-brand"><div className="wordmark"><Mark/>Satark</div>
    <h1>Check a message.<br/>Look out for family.</h1><p>Review suspicious requests and keep your trusted contacts close.</p></section>
    <form className="panel" onSubmit={login}><h2>Sign in to Satark</h2><p>Use your citizen or family account.</p>
    <label>Account<input autoComplete="username" value={username} onChange={e=>setUsername(e.target.value)} required/></label>
    <label>Password<input type="password" autoComplete="current-password" value={password} onChange={e=>setPassword(e.target.value)} required/></label>
    <button className="primary">Sign in</button>{error&&<p role="alert">{error}</p>}</form></main>;
  return <Current.Provider value={actor}><header><nav className="wrap session-nav" aria-label="Account">
    <a className="wordmark" href={actor.role==="family"?"/family":"/"}><Mark/>Satark</a>
    {actor.role==="citizen"&&<a aria-current={path==="/"?"page":undefined} href="/">Conversation Shield</a>}
    <a aria-current={path==="/family"?"page":undefined} href="/family">{actor.role==="citizen"?"Trusted Circle":"Family dashboard"}</a>
    <span className="user">{actor.username}</span><button onClick={async()=>{try {await signOut();location.replace("/");}catch {setError("Sign-out failed. Try again.");}}}>Sign out</button>
    {error&&<span role="alert">{error}</span>}
    </nav></header>{actor.role==="family" && path!=="/family"?null:children}</Current.Provider>;
}
