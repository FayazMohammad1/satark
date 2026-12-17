export function Mark() {
  return <svg className="mark" viewBox="0 0 40 44" aria-hidden="true">
    <path d="M20 2 37 9v11c0 10-8 18-17 22C10 38 3 30 3 20V9Z" fill="currentColor"/>
    <path d="m12 21 5 5 11-12" fill="none" stroke="var(--on-brand)" strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round"/>
  </svg>;
}

export function Banner({title,description,children}:{title:string;description:string;children?:React.ReactNode}) {
  return <div className="banner">
    <div><h1>{title}</h1><p>{description}</p></div>
    {children??<div className="seal" aria-hidden="true"><Mark/></div>}
  </div>;
}
