import { LanguageProvider } from "@/lib/language-context";
import AuthLocaleSwitcher from "./AuthLocaleSwitcher";

/**
 * Auth pages read their copy with `translations[lang]`, but nothing above them ever
 * mounted a LanguageProvider — the root layout supplies only SessionProvider. Without a
 * provider, `useLanguage()` falls back to its no-context branch, whose `lang` is the
 * literal "es" and whose `setLang` is a no-op, so every auth page rendered Spanish in
 * every locale and the `en`/`va` strings were unreachable.
 *
 * Bare provider, deliberately: `/auth/*` has no locale-prefixed siblings, so there is no
 * `initialLang` to seed and `localeRouted` must stay false. That is the same form
 * `app/dashboard/layout.tsx` uses — the language comes from the stored preference, which
 * the provider reads client-side after hydration.
 */
export default function AuthLayout({ children }: { children: React.ReactNode }) {
  return (
    <LanguageProvider>
      <AuthLocaleSwitcher />
      {children}
    </LanguageProvider>
  );
}
