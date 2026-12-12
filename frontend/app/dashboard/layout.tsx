import DashboardShell from "@/components/DashboardShell";
import { isOperator } from "@/lib/admin";

export default async function DashboardLayout({ children }: { children: React.ReactNode }) {
  return <DashboardShell isOperator={await isOperator()}>{children}</DashboardShell>;
}
