import Home from "@/app/_home/HomeClient";
import JsonLd from "@/components/JsonLd";
import { landingJsonLd, landingMetadata } from "@/lib/landing-meta";

// The landing itself is a client component (app/_home/HomeClient.tsx); this server
// file exists so the Spanish root can export metadata and structured data.
export const metadata = landingMetadata("es");

export default function Page() {
  return (
    <>
      <JsonLd data={landingJsonLd("es")} />
      <Home />
    </>
  );
}
