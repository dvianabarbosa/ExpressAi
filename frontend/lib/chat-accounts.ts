import { backendFetch, backendIsConfigured } from "@/lib/backend";

/**
 * Whether this address was already proven to the backend, which is how an account made in WhatsApp
 * starts. Such an owner may open the website without an invitation: with Google, or by
 * choosing a password from "forgot password". Never by registering, which proves nothing first. Anything uncertain is a no.
 */
export async function hasChatAccount(email: string): Promise<boolean> {
  if (!backendIsConfigured()) return false;
  try {
    const res = await backendFetch("/api/internal/start/account", {
      method: "POST",
      body: JSON.stringify({ email }),
    });
    return res.ok && (await res.json()).exists === true;
  } catch {
    return false;
  }
}
