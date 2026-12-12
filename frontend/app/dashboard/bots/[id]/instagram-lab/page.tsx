import { redirect } from "next/navigation";
import { auth } from "@/lib/auth";
import InstagramLabClient from "./InstagramLabClient";

// The Lab's composer is stateful and locale-aware, so it lives in a client component; this page
// exists to keep the session check on the server. middleware.ts already redirects an anonymous
// visitor away from /dashboard/*, but that guard is host-conditional and this page is the one
// dashboard surface that mints presigned object URLs, so it does not rely on it alone.
export default async function InstagramLabPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  const session = await auth();
  const { id } = await params;
  if (!session?.user?.email) {
    redirect(`/auth/signin?callbackUrl=${encodeURIComponent(`/bots/${id}/instagram-lab`)}`);
  }
  return <InstagramLabClient botId={id} />;
}
