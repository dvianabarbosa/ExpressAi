import { auth } from "@/lib/auth";

// Operator identities come only from the server environment: OPERATOR_EMAILS, a comma-separated
// list of sign-in emails. It is never NEXT_PUBLIC_, so the list cannot reach a client bundle.
// This module imports the auth config, so a client component cannot import it by accident.
// Empty or unset admits nobody. Every operator route re-checks here and the backend checks
// again (ADMIN_EMAILS): hiding a link is never the gate.
function operatorEmails(): Set<string> {
  return new Set(
    (process.env.OPERATOR_EMAILS ?? "")
      .split(",")
      .map((e) => e.trim().toLowerCase())
      .filter(Boolean),
  );
}

export function isOperatorEmail(email: string | null | undefined): boolean {
  return !!email && operatorEmails().has(email.toLowerCase());
}

/** The signed-in operator's email, or null for anyone else. */
export async function adminEmail(): Promise<string | null> {
  const session = await auth();
  const email = session?.user?.email;
  return isOperatorEmail(email) ? email!.toLowerCase() : null;
}

/** Whether the signed-in account is an operator. */
export async function isOperator(): Promise<boolean> {
  return (await adminEmail()) !== null;
}
