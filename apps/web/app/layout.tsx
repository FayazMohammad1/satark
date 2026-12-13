import "./style.css";
import {SessionGate} from "../components/session";
import type { ReactNode } from "react";

export const metadata = {title: "Satark · Conversation Shield", description: "Review a synthetic chat for signs of manipulation."};
export default function Layout({children}: {children: ReactNode}) {
  return <html lang="en"><body><SessionGate>{children}</SessionGate></body></html>;
}
