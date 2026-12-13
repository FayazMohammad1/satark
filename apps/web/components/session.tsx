"use client";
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
  if(!actor) return <main className="wrap phase"><h1>Sign in to Satark</h1><form className="panel" onSubmit={login}>
    <label>Account<input autoComplete="username" value={username} onChange={e=>setUsername(e.target.value)} required/></label>
    <label>Password<input type="password" autoComplete="current-password" value={password} onChange={e=>setPassword(e.target.value)} required/></label>
    <button className="primary">Sign in</button>{error&&<p role="alert">{error}</p>}</form></main>;
  return <Current.Provider value={actor}><nav className="wrap session-nav" aria-label="Account">
    {actor.role==="citizen"&&<a href="/">Conversation Shield</a>}
    <a href="/family">{actor.role==="citizen"?"Trusted Circle":"Family dashboard"}</a>
    <span>{actor.username}</span><button onClick={async()=>{try {await signOut();location.replace("/");}catch {setError("Sign-out failed. Try again.");}}}>Sign out</button>
    {error&&<span role="alert">{error}</span>}
    </nav>{actor.role==="family" && path!=="/family"?null:children}</Current.Provider>;
}
