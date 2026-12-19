import { test } from "node:test";
import assert from "node:assert/strict";
import { voiceBlockFor } from "./voice-block.ts";

test("a capped FREE account is told to upgrade", () => {
  assert.equal(voiceBlockFor({ plan: "FREE", spend: { capMicros: 2_000_000 } }), "plan");
});

test("a paid plan is not blocked, and needs no key of its own", () => {
  for (const plan of ["BASIC", "PRO", "BUSINESS"]) {
    assert.equal(voiceBlockFor({ plan, spend: { capMicros: 5_000_000 } }), null);
  }
});

test("a sponsored (uncapped) account is not blocked", () => {
  assert.equal(voiceBlockFor({ plan: "FREE", spend: { capMicros: null } }), null);
});

test("unreadable billing blocks nothing; the backend refuses the call itself", () => {
  assert.equal(voiceBlockFor(null), null);
  assert.equal(voiceBlockFor({ plan: "FREE", spend: null }), null);
});
