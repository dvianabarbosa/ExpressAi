// Whether the account's plan stops the voice-calls switch (spec ai-allowance). Pure and free of
// imports so the node test runner can load it directly.

/** The slice of GET /api/account/billing the switch needs: calls need a plan other than FREE,
 *  except for sponsored accounts, which have no cap at all. The call itself runs on the
 *  instance's OpenAI key, so there is nothing for the owner to add. */
export interface VoiceBilling {
  plan: string;
  spend?: {
    capMicros: number | null;
  } | null;
}

/** What stops the switch. null = nothing stops it (or billing could not be read; the backend
 *  refuses the call itself either way). */
export type VoiceBlock = "plan" | null;

export function voiceBlockFor(billing: VoiceBilling | null): VoiceBlock {
  if (!billing?.spend) return null;
  return billing.plan === "FREE" && billing.spend.capMicros != null ? "plan" : null;
}
