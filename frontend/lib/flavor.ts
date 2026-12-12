/**
 * Deployment-wide product flavor, mirroring the backend's PRODUCT_FLAVOR
 * (expressai.product.flavor). NEXT_PUBLIC_ vars are inlined at build time, so each
 * deployment (app.expressai.bot vs hrapp.expressai.bot) bakes its own flavor into
 * its build. In the HR flavor the bot's system prompt and category are platform-fixed
 * (backend drops any patch to them), so the UI hides those controls entirely.
 */
export const PRODUCT_FLAVOR =
  process.env.NEXT_PUBLIC_PRODUCT_FLAVOR === "HR" ? "HR" : "EXPRESSAI";

export const IS_HR = PRODUCT_FLAVOR === "HR";

/** Build-time switch for the Facebook sign-in buttons on /auth/signin and /auth/signup.
 *  Off by default (unset = falsy): the Facebook Login product, Advanced Access, and the
 *  callback URI registration are operator prerequisites on the Meta app, not something
 *  this build can guarantee. This also protects hrapp.expressai.bot, a separate build of
 *  this same tree whose callback URI is never registered with Meta, from inheriting a
 *  permanently broken button. The provider itself stays registered in lib/auth.ts either
 *  way — this flag only hides the entry points. */
export const FACEBOOK_LOGIN_ENABLED =
  process.env.NEXT_PUBLIC_FACEBOOK_LOGIN === "true";

export const PRODUCT_NAME = IS_HR ? "HRExpress" : "ExpressAi";

/** Sent as the personality on bot creation in the HR flavor: the create DTO requires a
 *  non-blank value, but the backend replaces it with the fixed HR system prompt. */
export const HR_PERSONALITY_PLACEHOLDER = "HR Assistant";

/** Rewrites the default product name inside a translated string to this flavor's brand
 *  (e.g. "Inicia sesión en ExpressAi" → "... HRExpress" on the HR deployment). */
export function branded(text: string): string {
  return IS_HR ? text.replaceAll("ExpressAi", PRODUCT_NAME) : text;
}
