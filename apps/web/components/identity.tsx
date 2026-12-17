import mark from "./mark.json";

export function Mark() {
  return <svg className="mark" viewBox="0 0 40 44" aria-hidden="true">
    <path d={mark.path} fill="currentColor" fillRule="evenodd"/>
  </svg>;
}

export function Banner({title,description,children}:{title:string;description:string;children?:React.ReactNode}) {
  return <div className="banner">
    <div><h1>{title}</h1><p>{description}</p></div>
    {children??<div className="seal" aria-hidden="true"><Mark/></div>}
  </div>;
}
