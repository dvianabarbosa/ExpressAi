import nodemailer from "nodemailer";
import { CONTACT_EMAIL } from "@/lib/operator-info";

const transporter = nodemailer.createTransport({
  host: process.env.EMAIL_SERVER_HOST,
  port: Number(process.env.EMAIL_SERVER_PORT) || 587,
  secure: false,
  auth: {
    user: process.env.EMAIL_SERVER_USER,
    pass: process.env.EMAIL_SERVER_PASSWORD,
  },
});

export async function sendPasswordResetEmail(email: string, token: string) {
  const baseUrl = process.env.NEXTAUTH_URL || "http://localhost:3001";
  const resetUrl = `${baseUrl}/auth/reset-password?token=${encodeURIComponent(token)}&email=${encodeURIComponent(email)}`;

  await transporter.sendMail({
    from: process.env.EMAIL_FROM || "noreply@expressai.bot",
    to: email,
    subject: "Reset your password - ExpressAi",
    html: `
      <div style="font-family: sans-serif; max-width: 480px; margin: 0 auto; padding: 24px;">
        <h2 style="color: #25D366;">ExpressAi</h2>
        <p>Click the button below to reset your password:</p>
        <a href="${resetUrl}" style="display: inline-block; background: #25D366; color: white; padding: 12px 24px; border-radius: 8px; text-decoration: none; font-weight: 600;">
          Reset Password
        </a>
        <p style="color: #666; font-size: 14px; margin-top: 24px;">
          Or copy this link: <br/>
          <a href="${resetUrl}" style="color: #25D366;">${resetUrl}</a>
        </p>
        <p style="color: #999; font-size: 12px;">This link expires in 1 hour. If you didn't request this, you can safely ignore this email.</p>
      </div>
    `,
  });
}

const PROVIDER_LABELS: Record<string, string> = {
  facebook: "Facebook",
  google: "Google",
};

/**
 * Sent when a social provider is linked to an account that already existed. Both OAuth
 * providers run with allowDangerousEmailAccountLinking, so a Facebook or Google identity
 * carrying an owner's email drops straight into their account with no confirmation step —
 * this notice is the only thing telling them a new way in now exists.
 */
export async function sendProviderLinkedEmail(email: string, provider: string) {
  const label = PROVIDER_LABELS[provider] ?? provider;
  const baseUrl = process.env.NEXTAUTH_URL || "http://localhost:3001";
  const supportEmail = process.env.EMAIL_SUPPORT || CONTACT_EMAIL;

  await transporter.sendMail({
    from: process.env.EMAIL_FROM || "noreply@expressai.bot",
    to: email,
    subject: `${label} sign-in was added to your ExpressAi account`,
    html: `
      <div style="font-family: sans-serif; max-width: 480px; margin: 0 auto; padding: 24px;">
        <h2 style="color: #25D366;">ExpressAi</h2>
        <p>You can now sign in to ExpressAi with <strong>${label}</strong>.</p>
        <p style="color: #666; font-size: 14px;">
          We added this because a ${label} account using <strong>${email}</strong> just signed in,
          and that is the email address on your ExpressAi account. Your existing sign-in methods
          keep working exactly as before.
        </p>
        <a href="${baseUrl}/dashboard" style="display: inline-block; background: #25D366; color: white; padding: 12px 24px; border-radius: 8px; text-decoration: none; font-weight: 600;">
          Go to your dashboard
        </a>
        <p style="color: #999; font-size: 12px; margin-top: 24px;">
          If this wasn't you, ${supportEmail ? `write to <a href="mailto:${supportEmail}" style="color: #25D366;">${supportEmail}</a>` : "contact the operator of this instance"}
          straight away — someone else may have access to your ${label} account.
        </p>
      </div>
    `,
  });
}

export async function sendVerificationEmail(
  email: string,
  token: string,
  callbackUrl?: string,
) {
  const baseUrl = process.env.NEXTAUTH_URL || "http://localhost:3001";
  const cb = callbackUrl ? `&callbackUrl=${encodeURIComponent(callbackUrl)}` : "";
  const verifyUrl = `${baseUrl}/api/auth/verify-email?token=${encodeURIComponent(token)}&email=${encodeURIComponent(email)}${cb}`;

  await transporter.sendMail({
    from: process.env.EMAIL_FROM || "noreply@expressai.bot",
    to: email,
    subject: "Verify your email - ExpressAi",
    html: `
      <div style="font-family: sans-serif; max-width: 480px; margin: 0 auto; padding: 24px;">
        <h2 style="color: #25D366;">ExpressAi</h2>
        <p>Click the button below to verify your email address:</p>
        <a href="${verifyUrl}" style="display: inline-block; background: #25D366; color: white; padding: 12px 24px; border-radius: 8px; text-decoration: none; font-weight: 600;">
          Verify Email
        </a>
        <p style="color: #666; font-size: 14px; margin-top: 24px;">
          Or copy this link: <br/>
          <a href="${verifyUrl}" style="color: #25D366;">${verifyUrl}</a>
        </p>
        <p style="color: #999; font-size: 12px;">This link expires in 24 hours.</p>
      </div>
    `,
  });
}
