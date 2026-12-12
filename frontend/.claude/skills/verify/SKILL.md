---
name: verify
description: Run the ExpressAi frontend locally against throwaway containers to verify auth/dashboard changes end-to-end
---

# Verifying the frontend locally

There is no committed local env — prod is the usual runtime. Recipe that works:

1. Throwaway services (Docker):
   - `docker run -d --rm --name xai-verify-mysql -e MYSQL_ROOT_PASSWORD=verify -e MYSQL_DATABASE=expressai -p 127.0.0.1:3307:3306 mysql:8`
   - `docker run -d --rm --name xai-verify-mailpit -p 127.0.0.1:1025:1025 -p 127.0.0.1:8025:8025 axllent/mailpit` (SMTP sink; read mail via `http://localhost:8025/api/v1/messages`)
2. Write `frontend/.env.local` (gitignored — delete after): `DATABASE_URL=mysql://root:verify@127.0.0.1:3307/expressai`, `NEXTAUTH_URL=http://localhost:3000`, `NEXTAUTH_SECRET=<anything>`, dummy `GOOGLE_CLIENT_ID/SECRET`, `EMAIL_SERVER_HOST=127.0.0.1`, `EMAIL_SERVER_PORT=1025`, `EMAIL_FROM=verify@localhost.test`.
3. Wait for `docker exec xai-verify-mysql mysqladmin ping -uroot -pverify --silent`, then `npx prisma db push`, then `npm run dev`.
4. Credentials login via curl: GET `/api/auth/csrf` with a cookie jar, POST `/api/auth/callback/credentials` form-encoded `csrfToken,email,password` with the same jar, then GET `/api/auth/session`. Login success = 302 to `/`; failure = 302 to `/auth/signin?error=...`.
5. Seed users with a `node -e` script using `@prisma/client` + `bcryptjs` (`hashSync(pw, 12)`, set `emailVerified`).

Gotchas:
- Google OAuth flow cannot be driven locally (dummy creds) — only credentials paths.
- Dashboard pages need the Java backend; auth/landing/api surfaces don't.
- Signup verification link arrives in Mailpit; follow it before credentials login (authorize rejects unverified emails).
- Cleanup: kill `next dev`, `docker stop xai-verify-mysql xai-verify-mailpit`, delete `.env.local`.
