import { NextRequest } from "next/server";
import { proxyLab } from "../proxy";

// The account's real recent media for the grid preview. A thin proxy on purpose: the Instagram
// token never leaves the backend, so the web container only ever sees image URLs.
export async function GET(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return proxyLab(id, "/grid");
}
