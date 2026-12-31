"use client";

import { useEffect, useState } from "react";
import { IS_HR } from "@/lib/flavor";

/**
 * Whether the owner still has to put the admin assistant on their phone, which the server demands
 * before it creates an assistant (spec admin-before-assistants). Undefined while unknown. An
 * unreadable answer counts as no: the server still refuses.
 */
export function useAdminRequired(): boolean | undefined {
  const [required, setRequired] = useState<boolean | undefined>(IS_HR ? false : undefined);
  useEffect(() => {
    if (IS_HR) return;
    fetch("/api/account/manager-invite")
      .then((r) => (r.ok ? r.json() : Promise.reject()))
      .then((invite: { available: boolean; state: string }) =>
        setRequired(invite.available && invite.state !== "LINKED"),
      )
      .catch(() => setRequired(false));
  }, []);
  return required;
}
