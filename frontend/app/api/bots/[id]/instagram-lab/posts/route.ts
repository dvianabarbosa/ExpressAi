import { NextRequest } from "next/server";
import { proxyLab } from "../proxy";

// The bot's Lab posts, newest first.
export async function GET(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return proxyLab(id, "/posts");
}
