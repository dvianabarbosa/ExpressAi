import { test } from "node:test";
import assert from "node:assert/strict";
import { spendBanner } from "./spend-banner.ts";

const uncapped = { capMicros: null, percentUsed: 0, reached: false };

test("an account with no allowance sees no banner, whatever it has spent", () => {
  assert.equal(spendBanner(uncapped, "BUSINESS", []), null);
  assert.equal(spendBanner({ ...uncapped, percentUsed: 100, reached: true }, "FREE", ["BASIC"]), null);
});

test("below 80 % there is no banner", () => {
  assert.equal(
    spendBanner({ capMicros: 5_000_000, percentUsed: 79, reached: false }, "BASIC", ["PRO"]),
    null,
  );
});

test("at 80 % the banner warns", () => {
  assert.deepEqual(
    spendBanner({ capMicros: 5_000_000, percentUsed: 80, reached: false }, "BASIC", ["BASIC", "PRO"]),
    { kind: "warn", canUpgrade: true },
  );
});

test("once the allowance is used the banner says so", () => {
  assert.deepEqual(
    spendBanner({ capMicros: 2_000_000, percentUsed: 100, reached: true }, "FREE", ["BASIC", "PRO"]),
    { kind: "reached", canUpgrade: true },
  );
});

test("without a higher plan on offer the banner only says when the allowance resets", () => {
  assert.deepEqual(
    spendBanner({ capMicros: 40_000_000, percentUsed: 100, reached: true }, "BUSINESS", ["BASIC", "PRO"]),
    { kind: "reached", canUpgrade: false },
  );
  assert.deepEqual(
    spendBanner({ capMicros: 2_000_000, percentUsed: 100, reached: true }, "FREE", []),
    { kind: "reached", canUpgrade: false },
  );
});
