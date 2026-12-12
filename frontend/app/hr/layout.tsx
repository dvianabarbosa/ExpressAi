import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "HRExpress — WhatsApp AI Agents for HR & Recruitment",
  description:
    "Automate HR and hiring on WhatsApp. AI agents that pre-screen candidates, schedule interviews, onboard new hires and answer employee questions — 24/7, on the app your team already uses.",
};

export default function HrLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return children;
}
