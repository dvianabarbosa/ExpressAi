"use client";

import { useSearchParams } from "next/navigation";

/** Known fee table (cents) — mirrors the backend's ParkingZoneMessages so a tampered `amount`
 *  param can never show a price below the official one. Tarifa 0 = unpublished → tariff 1. */
const FEES: Record<number, Record<number, number>> = {
  1: { 15: 25, 30: 50, 60: 95, 100: 160 },
  2: { 15: 20, 30: 35, 60: 65, 100: 110 },
};

function euros(cents: number): string {
  return `${Math.floor(cents / 100)},${String(cents % 100).padStart(2, "0")} €`;
}

export default function ParkingCheckout() {
  const params = useSearchParams();
  const min = Number(params.get("min"));
  const tarifaParam = Number(params.get("tarifa"));
  const tarifa = tarifaParam === 2 ? 2 : 1;
  const amount = FEES[tarifa]?.[min];
  const plate = (params.get("plate") ?? "").replace(/[^A-Za-z0-9]/g, "").toUpperCase();

  if (!amount) {
    return (
      <main className="min-h-screen flex items-center justify-center bg-zinc-50 p-6">
        <div className="bg-white rounded-2xl shadow-sm border border-zinc-100 p-8 max-w-md text-center">
          <div className="text-5xl mb-3">🅿️</div>
          <h1 className="text-xl font-semibold mb-2">Enlace no válido</h1>
          <p className="text-sm text-zinc-500">
            Este enlace de pago está incompleto o ha caducado. Vuelve a WhatsApp y elige de nuevo
            el tiempo de estacionamiento.
          </p>
        </div>
      </main>
    );
  }

  return (
    <main className="min-h-screen flex items-center justify-center bg-zinc-50 p-6">
      <div className="bg-white rounded-2xl shadow-sm border border-zinc-100 p-8 max-w-md w-full">
        <div className="text-5xl mb-3 text-center">🅿️</div>
        <h1 className="text-xl font-semibold mb-1 text-center">Zona azul — Castelló de la Plana</h1>
        <p className="text-sm text-zinc-500 text-center mb-6">Estacionamiento regulado (ORA)</p>

        <dl className="divide-y divide-zinc-100 border border-zinc-100 rounded-xl px-4 mb-6">
          {plate && (
            <div className="flex justify-between py-3 text-sm">
              <dt className="text-zinc-500">Matrícula</dt>
              <dd className="font-mono font-medium tracking-wider">{plate}</dd>
            </div>
          )}
          <div className="flex justify-between py-3 text-sm">
            <dt className="text-zinc-500">Tiempo</dt>
            <dd className="font-medium">{min} minutos</dd>
          </div>
          <div className="flex justify-between py-3 text-sm">
            <dt className="text-zinc-500">Tarifa</dt>
            <dd className="font-medium">
              {tarifaParam === 0 ? "1 (por confirmar en el tramo)" : String(tarifa)}
            </dd>
          </div>
          <div className="flex justify-between py-3 text-sm">
            <dt className="text-zinc-500">Importe</dt>
            <dd className="font-semibold text-base">{euros(amount)}</dd>
          </div>
        </dl>

        <button
          disabled
          className="w-full rounded-xl bg-zinc-200 text-zinc-500 font-medium py-3 text-sm cursor-not-allowed"
        >
          Pagar {euros(amount)} — muy pronto
        </button>
        <p className="text-xs text-zinc-400 text-center mt-4">
          El pago online está en pruebas y aún no procesa cobros. Mientras tanto, paga en el
          parquímetro más cercano. Recibirás la confirmación por WhatsApp cuando esté activo.
        </p>
      </div>
    </main>
  );
}
