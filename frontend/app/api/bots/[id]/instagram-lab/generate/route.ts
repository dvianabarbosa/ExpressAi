import { NextRequest } from "next/server";
import { proxyLab } from "../proxy";

// Generates a new DRAFT from the owner's steer. Costs a model call plus a render, so this is the
// slow one — the UI keeps its button disabled until it answers.
export async function POST(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const body = await req.text();
  // GenerateRequest is @RequestBody(required = false), but the internal token header already
  // pins Content-Type: application/json, so send an object rather than an empty JSON body.
  return proxyLab(id, "/generate", { method: "POST", body: body || "{}" });
}
