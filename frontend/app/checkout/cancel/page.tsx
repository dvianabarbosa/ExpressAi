/** Landing page when the customer abandons a Stripe Checkout Session. */
export default function CheckoutCancelPage() {
  return (
    <main className="min-h-screen flex items-center justify-center bg-zinc-50 p-6">
      <div className="bg-white rounded-2xl shadow-sm border border-zinc-100 p-8 max-w-md text-center">
        <div className="text-5xl mb-3">↩️</div>
        <h1 className="text-xl font-semibold mb-2">Pago cancelado</h1>
        <p className="text-sm text-zinc-500">
          No te hemos cobrado. Vuelve a WhatsApp para retomar el pedido cuando quieras.
        </p>
      </div>
    </main>
  );
}
