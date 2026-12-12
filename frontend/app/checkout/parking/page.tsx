import { Suspense } from "react";
import ParkingCheckout from "./ParkingCheckout";

/** Conceptual parking-payment landing page (a parking-payment demo). The WhatsApp bot links here after the
 *  customer picks a parking duration; real Stripe payment is not wired yet, so the page recaps
 *  the selection and says online payment is being enabled. Public route: /checkout/* is exempt
 *  from auth in middleware.ts (customers are never logged-in operators). */
export default function ParkingCheckoutPage() {
  return (
    <Suspense>
      <ParkingCheckout />
    </Suspense>
  );
}
