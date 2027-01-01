"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";

// Operator tool (English only): the WhatsApp numbers customers manage their assistants from.

interface ManagerNumber {
  phoneId: string;
  wabaId: string;
  digits: string;
  capacity: number;
  used: number;
  /** Meta's answer on the first message, or null: not submitted, or Meta could not be read. */
  templateStatus: string | null;
  /** The same for the message to visitors of the landing page. */
  startStatus: string | null;
  /** The newest invitation of the last seven days that Meta did not deliver. */
  lastRefusal: { reason: string; at: string } | null;
}

interface Account {
  userId: string;
  email: string;
  phoneId: string | null;
  waiting: boolean;
}

interface Inventory {
  numbers: ManagerNumber[];
  accounts: Account[];
}

const ERRORS: Record<string, string> = {
  manager_on_app:
    "This number is open in the WhatsApp Business app, so whoever has that phone could read the customer's chats. Use a number that is on no app.",
  manager_pin_required:
    "Meta has not registered this number yet. Type a new six-digit PIN and add it again.",
  manager_unconfirmed:
    "Meta did not confirm this number. Check both IDs, and that the number is verified in WhatsApp Manager.",
  manager_number_reserved: "This number is already the manager number in the server settings.",
  manager_template_failed: "Meta refused the first message.",
  manager_conflict:
    "Not possible: the number is in use, full or already on the list, or the account already has one. Reload the page and check.",
};

const field =
  "mt-1 w-full min-h-[40px] rounded-lg border border-zinc-200 dark:border-zinc-700 bg-white dark:bg-zinc-900 px-3 py-2 text-sm text-zinc-900 dark:text-zinc-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]";
const primaryBtn =
  "inline-flex items-center justify-center min-h-[40px] bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] focus-visible:ring-offset-2 dark:focus-visible:ring-offset-zinc-900 disabled:opacity-50";
const secondaryBtn =
  "inline-flex items-center justify-center min-h-[40px] border border-zinc-200 dark:border-zinc-700 text-zinc-700 dark:text-zinc-200 text-sm font-medium px-4 py-2 rounded-lg hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366] disabled:opacity-50";
const dangerBtn =
  "inline-flex items-center justify-center min-h-[40px] bg-red-600 text-white text-sm font-medium px-4 py-2 rounded-lg hover:bg-red-700 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-500 disabled:opacity-50";
const card =
  "rounded-2xl border border-zinc-100 dark:border-zinc-800 bg-white dark:bg-zinc-900 p-6";

export default function ManagerNumbersPage() {
  const [data, setData] = useState<Inventory | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  /** The change waiting for a second click: `unassign:<user>` or `remove:<number>`. */
  const [asking, setAsking] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      const res = await fetch("/api/admin/manager-numbers");
      if (res.status === 403) throw new Error("This page is for the platform operator only.");
      if (!res.ok) throw new Error(`Could not load the numbers (HTTP ${res.status}).`);
      setData(await res.json());
      setLoadError(null);
    } catch (e) {
      setLoadError(e instanceof Error ? e.message : "Could not load the numbers.");
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  async function change(body: Record<string, unknown>, success: string) {
    if (busy) return false;
    setBusy(true);
    setError(null);
    setDone(null);
    try {
      const res = await fetch("/api/admin/manager-numbers", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      if (!res.ok) {
        const failure = await res.json().catch(() => null);
        const detail = failure?.error === "manager_template_failed" ? ` ${failure.message ?? ""}` : "";
        setError(ERRORS[failure?.error]?.concat(detail) ?? `That did not work (HTTP ${res.status}). Check the values and try again.`);
        return false;
      }
      setDone(success);
      return true;
    } catch {
      setError("No answer from the server. Reload the page to see whether it was done.");
      return false;
    } finally {
      setBusy(false);
      setAsking(null);
      load();
    }
  }

  async function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = e.currentTarget;
    const values = new FormData(form);
    const text = (name: string) => String(values.get(name) ?? "").trim();
    const ok = await change(
      {
        action: "add",
        phoneId: text("phoneId"),
        wabaId: text("wabaId"),
        userId: text("userId") || null,
        capacity: Number(text("capacity")) || 1,
        pin: text("pin") || null,
      },
      "Number added.",
    );
    if (ok) form.reset();
  }

  if (!data) {
    return loadError ? (
      <p className="text-sm text-red-600 dark:text-red-400" role="alert">{loadError}</p>
    ) : (
      <p className="text-sm text-zinc-500 dark:text-zinc-400" role="status">Loading…</p>
    );
  }

  const without = data.accounts.filter((a) => !a.phoneId);
  const waiting = without.filter((a) => a.waiting);

  return (
    <div className="max-w-3xl space-y-6">
      <div>
        <h1 className="text-xl md:text-2xl font-bold">Manager numbers</h1>
        <p className="mt-1 text-sm text-zinc-500 dark:text-zinc-400">
          The WhatsApp numbers your customers write to when they manage their assistants. The number in
          the server settings is not listed here.
        </p>
      </div>

      {(error || loadError) && (
        <p className="text-sm text-red-600 dark:text-red-400" role="alert">{error ?? loadError}</p>
      )}
      {done && <p className="text-sm text-green-700 dark:text-green-300" role="status">{done}</p>}

      <section className={card}>
        <h2 className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">
          Waiting for a number ({waiting.length})
        </h2>
        {waiting.length === 0 ? (
          <p className="mt-2 text-sm text-zinc-500 dark:text-zinc-400">Nobody is waiting.</p>
        ) : (
          <ul className="mt-2 space-y-1 text-sm">
            {waiting.map((a) => (
              <li key={a.userId} className="break-all">{a.email}</li>
            ))}
          </ul>
        )}
      </section>

      {data.numbers.map((n) => {
        const users = data.accounts.filter((a) => a.phoneId === n.phoneId);
        return (
          <section key={n.phoneId} className={card}>
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <h2 className="font-mono text-sm font-semibold">+{n.digits}</h2>
                <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">
                  {n.used} of {n.capacity} used · Phone number ID {n.phoneId}
                </p>
                <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">
                  First message to new customers: {n.templateStatus ?? "not found"}
                </p>
                <p className="mt-1 text-xs text-zinc-500 dark:text-zinc-400">
                  First message to website visitors: {n.startStatus ?? "not found"}
                </p>
                {n.lastRefusal && (
                  <p className="mt-1 break-words text-xs text-red-600 dark:text-red-400">
                    Last message not delivered, {new Date(n.lastRefusal.at).toLocaleString("en-GB")}:{" "}
                    {n.lastRefusal.reason}
                  </p>
                )}
                {(!n.templateStatus || !n.startStatus) && (
                  <button
                    type="button"
                    className={`mt-2 ${secondaryBtn}`}
                    disabled={busy}
                    onClick={() => change({ action: "template", phoneId: n.phoneId }, "Sent to Meta for approval.")}
                  >
                    Send what is missing to Meta for approval
                  </button>
                )}
              </div>
              {n.used === 0 &&
                (asking === `remove:${n.phoneId}` ? (
                  <div className="flex flex-wrap gap-2">
                    <button
                      type="button"
                      className={dangerBtn}
                      disabled={busy}
                      onClick={() => change({ action: "remove", phoneId: n.phoneId }, "Number removed.")}
                    >
                      Yes, remove
                    </button>
                    <button type="button" className={secondaryBtn} onClick={() => setAsking(null)}>
                      Cancel
                    </button>
                  </div>
                ) : (
                  <button
                    type="button"
                    className={secondaryBtn}
                    onClick={() => setAsking(`remove:${n.phoneId}`)}
                  >
                    Remove
                  </button>
                ))}
            </div>

            {users.map((a) => (
              <div
                key={a.userId}
                className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-zinc-100 dark:border-zinc-800 pt-4 text-sm"
              >
                <span className="break-all">{a.email}</span>
                {asking === `unassign:${a.userId}` ? (
                  <div className="flex flex-wrap items-center gap-2">
                    <span>This unlinks their phone.</span>
                    <button
                      type="button"
                      className={dangerBtn}
                      disabled={busy}
                      onClick={() =>
                        change({ action: "unassign", phoneId: n.phoneId, userId: a.userId }, "Number taken back.")
                      }
                    >
                      Yes, take it back
                    </button>
                    <button type="button" className={secondaryBtn} onClick={() => setAsking(null)}>
                      Cancel
                    </button>
                  </div>
                ) : (
                  <button
                    type="button"
                    className={secondaryBtn}
                    onClick={() => setAsking(`unassign:${a.userId}`)}
                  >
                    Take back
                  </button>
                )}
              </div>
            ))}

            {n.used < n.capacity && without.length > 0 && (
              <form
                className="mt-4 flex flex-wrap items-end gap-3 border-t border-zinc-100 dark:border-zinc-800 pt-4"
                onSubmit={(e) => {
                  e.preventDefault();
                  const userId = new FormData(e.currentTarget).get("userId");
                  change({ action: "assign", phoneId: n.phoneId, userId }, "Number given to the account.");
                }}
              >
                <label className="min-w-0 flex-1 text-sm">
                  Give to
                  <AccountSelect accounts={without} required />
                </label>
                <button type="submit" className={secondaryBtn} disabled={busy}>
                  Give
                </button>
              </form>
            )}

            <form
              key={n.capacity}
              className="mt-4 flex flex-wrap items-end gap-3 border-t border-zinc-100 dark:border-zinc-800 pt-4"
              onSubmit={(e) => {
                e.preventDefault();
                const capacity = Number(new FormData(e.currentTarget).get("capacity"));
                change({ action: "capacity", phoneId: n.phoneId, capacity }, "Saved.");
              }}
            >
              <label className="text-sm">
                Accounts on this number
                <input
                  name="capacity"
                  type="number"
                  min={Math.max(1, n.used)}
                  max={1000}
                  required
                  defaultValue={n.capacity}
                  className={field}
                />
              </label>
              <button type="submit" className={secondaryBtn} disabled={busy}>
                Save
              </button>
            </form>
          </section>
        );
      })}

      <form className={`${card} space-y-4`} onSubmit={add}>
        <div>
          <h2 className="text-sm font-semibold text-zinc-700 dark:text-zinc-200">Add a number</h2>
          <p className="mt-1 text-sm text-zinc-500 dark:text-zinc-400">
            First add and verify it in WhatsApp Manager, where both IDs are shown. It must not be open in
            WhatsApp or WhatsApp Business on any phone.
          </p>
        </div>
        <label className="block text-sm">
          Phone number ID
          <input name="phoneId" required inputMode="numeric" pattern="[1-9][0-9]*" autoComplete="off" className={field} />
        </label>
        <label className="block text-sm">
          WhatsApp Business Account ID
          <input name="wabaId" required inputMode="numeric" pattern="[1-9][0-9]*" autoComplete="off" className={field} />
        </label>
        <label className="block text-sm">
          Give to
          <AccountSelect accounts={without} />
        </label>
        <label className="block text-sm">
          Accounts on this number
          <input name="capacity" type="number" min={1} max={1000} defaultValue={1} required className={field} />
        </label>
        <label className="block text-sm">
          New six-digit PIN
          <input
            name="pin"
            type="password"
            inputMode="numeric"
            pattern="[0-9]{6}"
            autoComplete="new-password"
            aria-describedby="pin-help"
            className={field}
          />
          <span id="pin-help" className="mt-1 block text-xs text-zinc-500 dark:text-zinc-400">
            Only for a number Meta has not registered yet. It becomes the number&apos;s two-step PIN.
            ExpressAi does not keep it, so write it down.
          </span>
        </label>
        <button type="submit" className={primaryBtn} disabled={busy}>
          {busy ? "Checking with Meta…" : "Add number"}
        </button>
      </form>
    </div>
  );
}

function AccountSelect({ accounts, required = false }: { accounts: Account[]; required?: boolean }) {
  return (
    <select name="userId" required={required} defaultValue="" className={field}>
      <option value="">{required ? "Choose an account" : "Whoever has waited longest"}</option>
      {accounts.map((a) => (
        <option key={a.userId} value={a.userId}>
          {a.email}
          {a.waiting ? " (waiting)" : ""}
        </option>
      ))}
    </select>
  );
}
