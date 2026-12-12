import { NextRequest } from "next/server";
import { proxyLab } from "../proxy";

// The template contract — field names, their maxChars, and the palettes each template supports.
// The dashboard's character counters read their limits from here so there is no second copy to
// drift from InstagramTemplates.java.
export async function GET(_req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return proxyLab(id, "/templates");
}
