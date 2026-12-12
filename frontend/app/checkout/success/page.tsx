/** Landing page after a Stripe Checkout Session completes successfully.
 *  Stripe redirects the customer here with ?session_id=cs_… in the URL.
 *  The actual order completion happens server-side via the webhook handler — this page is just
 *  a courteous closing-of-the-loop so the customer doesn't see Stripe's generic "thanks". */
export default function CheckoutSuccessPage() {
  return (
    <main className="min-h-screen flex items-center justify-center bg-zinc-50 p-6">
      <div className="bg-white rounded-2xl shadow-sm border border-zinc-100 p-8 max-w-md text-center">
        <div className="text-5xl mb-3">✅</div>
        <h1 className="text-xl font-semibold mb-2">¡Pago recibido!</h1>
        <p className="text-sm text-zinc-500">
          Gracias por tu compra. Puedes volver a WhatsApp para continuar la conversación —
          recibirás la confirmación del pedido en breve.
        </p>
      </div>
    </main>
  );
}
