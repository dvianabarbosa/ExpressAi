import { proxyBackendRoute } from "@/lib/backend-proxy";

/** Which provider-backed features this instance has credentials for (booleans only). */
export async function GET() {
  return proxyBackendRoute("/api/instance/features");
}
