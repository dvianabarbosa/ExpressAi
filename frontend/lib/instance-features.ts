"use client";

import { useEffect, useState } from "react";

/** Mirrors the backend's GET /api/instance/features: booleans only, no values or secrets. */
export type InstanceFeatures = {
  whatsapp: boolean;
  instagram: boolean;
  google: boolean;
  stripeConnect: boolean;
  voice: boolean;
  objectStorage: boolean;
  platformMail: boolean;
  platformAi: { anthropic: boolean; openai: boolean; gemini: boolean };
  managerWhatsapp?: boolean;
};

let cached: Promise<InstanceFeatures | null> | null = null;

function load(): Promise<InstanceFeatures | null> {
  // One request per page load, shared by every card that asks. A failed request is not cached,
  // and it leaves the answer unknown rather than "off": a transient error must not lock the
  // owner out of a feature the instance does have.
  cached ??= fetch("/api/instance/features")
    .then((res) => (res.ok ? (res.json() as Promise<InstanceFeatures>) : null))
    .catch(() => null)
    .then((features) => {
      if (!features) cached = null;
      return features;
    });
  return cached;
}

function useInstanceFeaturesState(): {
  features: InstanceFeatures | null;
  loading: boolean;
} {
  const [features, setFeatures] = useState<InstanceFeatures | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let live = true;
    load().then((f) => {
      if (live) {
        setFeatures(f);
        setLoading(false);
      }
    });
    return () => {
      live = false;
    };
  }, []);

  return { features, loading };
}

/** Whether this account links through a manager number of its own (`shared`), or is waiting for one.
 *  `shared` is null once loaded when nobody could say: the per-assistant steps must not be offered
 *  then, because the server refuses them to an account with a manager number. */
export function useSharedManager(): { shared: boolean | null; waiting: boolean; loading: boolean } {
  const [state, setState] = useState<{ shared: boolean | null; waiting: boolean; loading: boolean }>({
    shared: null,
    waiting: false,
    loading: true,
  });

  useEffect(() => {
    let live = true;
    fetch("/api/account/manager-link")
      .then((res) => (res.ok ? res.json() : null))
      .catch(() => null)
      .then((status) => {
        if (!live) return;
        setState({
          shared: typeof status?.available === "boolean" ? status.available : null,
          waiting: status?.waiting === true,
          loading: false,
        });
      });
    return () => {
      live = false;
    };
  }, []);

  return state;
}

/** The instance's features, or null while loading or when they could not be read. A control is
 *  disabled only on an explicit `false`, so `features?.google === false` is the test to use. */
export function useInstanceFeatures(): InstanceFeatures | null {
  const { features } = useInstanceFeaturesState();
  return features;
}
