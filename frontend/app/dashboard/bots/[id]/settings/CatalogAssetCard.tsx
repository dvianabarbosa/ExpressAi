"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useLanguage } from "@/lib/language-context";
import { translations } from "@/lib/translations";

interface CatalogAsset {
  id: string;
  name: string;
  catalog: {
    metaCatalogId: string;
    businessId: string;
    origin: "CREATED" | "ATTACHED";
    wabaConnected: boolean;
    wabaConnectedAt: string | null;
  };
}

interface CatalogProduct {
  retailerId: string;
  name: string;
  description: string | null;
  amountMinor: number;
  currency: string;
  available: boolean;
  inventory: number | null;
  category: string | null;
  imageUrl: string | null;
}

interface ProductForm {
  retailerId: string | null;
  name: string;
  description: string;
  price: string;
  currency: string;
  available: boolean;
  inventory: string;
  category: string;
  imageUrl: string;
}

const EMPTY_FORM: ProductForm = {
  retailerId: null, name: "", description: "", price: "", currency: "EUR",
  available: true, inventory: "", category: "", imageUrl: "",
};

const inputClass =
  "w-full border border-zinc-200 dark:border-zinc-700 rounded-lg px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-[#25D366] transition-colors dark:bg-zinc-900 dark:text-zinc-100 dark:placeholder-zinc-500";
const labelClass = "block text-xs font-medium text-zinc-700 dark:text-zinc-200 mb-1";
const primaryButton =
  "bg-[#25D366] text-[#052e16] text-sm font-medium px-4 py-2 rounded-lg hover:bg-[#1ebe5d] transition-colors disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]";
const ghostButton =
  "text-sm font-medium px-3 py-2 rounded-lg border border-zinc-200 dark:border-zinc-700 hover:bg-zinc-50 dark:hover:bg-zinc-800 transition-colors disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]";

async function readError(res: Response, fallback: string): Promise<string> {
  const data = await res.json().catch(() => ({}));
  return (data && typeof data.error === "string" && data.error) || fallback;
}

function formatAmount(amountMinor: number, currency: string) {
  return (amountMinor / 100).toFixed(2) + " " + currency;
}

export default function CatalogAssetCard({
  botId,
  onProductCountChange,
}: {
  botId: string;
  onProductCountChange?: (count: number) => void;
}) {
  const { lang } = useLanguage();
  const t = translations[lang];

  const [asset, setAsset] = useState<CatalogAsset | null>(null);
  const [loaded, setLoaded] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [connectError, setConnectError] = useState("");
  const [botHasWhatsapp, setBotHasWhatsapp] = useState(false);

  const [catalogId, setCatalogId] = useState("");

  const [products, setProducts] = useState<CatalogProduct[]>([]);
  const [productsLoaded, setProductsLoaded] = useState(false);
  const [form, setForm] = useState<ProductForm | null>(null);
  const [saving, setSaving] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [formError, setFormError] = useState("");
  const [rowError, setRowError] = useState<{ retailerId: string; message: string } | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);

  const fetchAsset = useCallback(async () => {
    try {
      const res = await fetch(`/api/bots/${botId}/assets/catalog`);
      if (res.ok) setAsset(await res.json());
      else if (res.status === 404) setAsset(null);
    } catch {
      // backend not configured — silent, same as the rest of the settings page
    } finally {
      setLoaded(true);
    }
  }, [botId]);

  const fetchBot = useCallback(async () => {
    try {
      const res = await fetch(`/api/bots/${botId}`);
      if (res.ok) {
        const bot = await res.json();
        setBotHasWhatsapp(Boolean(bot?.whatsappBusinessAccountId));
      }
    } catch { /* silent */ }
  }, [botId]);

  const fetchProducts = useCallback(async () => {
    try {
      const res = await fetch(`/api/bots/${botId}/assets/catalog/products`);
      if (res.ok) {
        const data = await res.json();
        if (Array.isArray(data)) {
          setProducts(data);
          onProductCountChange?.(data.length);
        }
      } else {
        setError(await readError(res, t.somethingWentWrong));
      }
    } catch { /* silent */ } finally {
      setProductsLoaded(true);
    }
  }, [botId, onProductCountChange, t.somethingWentWrong]);

  useEffect(() => { fetchAsset(); fetchBot(); }, [fetchAsset, fetchBot]);
  useEffect(() => { if (asset) fetchProducts(); else { setProducts([]); onProductCountChange?.(0); } }, [asset, fetchProducts, onProductCountChange]);

  async function handleAttach() {
    setError(""); setConnectError(""); setBusy(true);
    const res = await fetch(`/api/bots/${botId}/assets/catalog`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ mode: "ATTACH", catalogId: catalogId.trim() }),
    });
    setBusy(false);
    if (res.status === 400) { setError(t.catalogNotLinked); return; }
    if (!res.ok) { setError(await readError(res, t.somethingWentWrong)); return; }
    const data = await res.json();
    setAsset(data.asset);
    if (data.connectError) setConnectError(data.connectError);
    setCatalogId("");
  }

  /** Read-only: Meta refuses the connect call itself for small-business accounts, so the owner
   *  connects the catalog in WhatsApp Manager and this only refreshes our stamp. */
  async function handleCheckConnection() {
    setConnectError(""); setBusy(true);
    const res = await fetch(`/api/bots/${botId}/assets/catalog/check-connection`, { method: "POST" });
    setBusy(false);
    if (!res.ok) { setConnectError(await readError(res, t.somethingWentWrong)); return; }
    setAsset(await res.json());
  }

  async function handleDetach() {
    if (!confirm(t.catalogDetachConfirm)) return;
    setError(""); setBusy(true);
    const res = await fetch(`/api/bots/${botId}/assets/catalog`, { method: "DELETE" });
    setBusy(false);
    if (!res.ok) { setError(await readError(res, t.somethingWentWrong)); return; }
    setAsset(null); setForm(null);
  }

  function openCreate() { setFormError(""); setForm({ ...EMPTY_FORM }); }
  function openEdit(p: CatalogProduct) {
    setFormError("");
    setForm({
      retailerId: p.retailerId, name: p.name, description: p.description ?? "",
      price: (p.amountMinor / 100).toFixed(2), currency: p.currency, available: p.available,
      inventory: p.inventory === null ? "" : String(p.inventory), category: p.category ?? "", imageUrl: p.imageUrl ?? "",
    });
  }

  async function handleImage(file: File | undefined) {
    if (!file || !form) return;
    setUploading(true); setFormError("");
    const body = new FormData();
    body.append("file", file, file.name);
    const res = await fetch(`/api/bots/${botId}/assets/catalog/products/images`, { method: "POST", body });
    setUploading(false);
    if (!res.ok) { setFormError(await readError(res, t.somethingWentWrong)); return; }
    const data = await res.json();
    setForm((f) => (f ? { ...f, imageUrl: data.url } : f));
  }

  async function handleSave() {
    if (!form) return;
    const priceStr = form.price.trim().replace(",", ".");
    if (priceStr === "") { setFormError(t.catalogProductPriceRequired); return; }
    const amountMinor = Math.round(Number(priceStr) * 100);
    if (!Number.isFinite(amountMinor)) { setFormError(t.catalogProductPriceRequired); return; }
    if (!form.name.trim() || amountMinor < 0) { setFormError(t.somethingWentWrong); return; }
    if (!form.imageUrl) { setFormError(t.catalogProductImageRequired); return; }
    const inventory = form.inventory.trim() === "" ? null : Math.max(0, Math.floor(Number(form.inventory)));
    const payload = {
      name: form.name.trim(), description: form.description.trim() || null, amountMinor,
      currency: form.currency.trim().toUpperCase() || "EUR", available: form.available, inventory,
      category: form.category.trim() || null, imageUrl: form.imageUrl,
    };
    setSaving(true); setFormError("");
    const res = form.retailerId
      ? await fetch(`/api/bots/${botId}/assets/catalog/products/${encodeURIComponent(form.retailerId)}`, {
          method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload) })
      : await fetch(`/api/bots/${botId}/assets/catalog/products`, {
          method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload) });
    setSaving(false);
    if (!res.ok) { setFormError(await readError(res, t.somethingWentWrong)); return; }
    const saved: CatalogProduct = await res.json();
    // Optimistic: Meta's list can lag a write by a few seconds.
    setProducts((prev) => {
      const next = form.retailerId ? prev.map((p) => (p.retailerId === saved.retailerId ? saved : p)) : [...prev, saved];
      onProductCountChange?.(next.length);
      return next;
    });
    setForm(null);
  }

  async function handleToggleAvailable(p: CatalogProduct) {
    setRowError(null);
    const res = await fetch(`/api/bots/${botId}/assets/catalog/products/${encodeURIComponent(p.retailerId)}`, {
      method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ available: !p.available }) });
    if (!res.ok) { setRowError({ retailerId: p.retailerId, message: await readError(res, t.somethingWentWrong) }); return; }
    const saved: CatalogProduct = await res.json();
    setProducts((prev) => prev.map((x) => (x.retailerId === saved.retailerId ? saved : x)));
  }

  async function handleDelete(p: CatalogProduct) {
    if (!confirm(t.catalogProductDeleteConfirm)) return;
    setRowError(null);
    const res = await fetch(`/api/bots/${botId}/assets/catalog/products/${encodeURIComponent(p.retailerId)}`, { method: "DELETE" });
    if (!res.ok) { setRowError({ retailerId: p.retailerId, message: await readError(res, t.somethingWentWrong) }); return; }
    setProducts((prev) => {
      const next = prev.filter((x) => x.retailerId !== p.retailerId);
      onProductCountChange?.(next.length);
      return next;
    });
  }

  const editor = form && (
    <div className="border border-zinc-200 dark:border-zinc-700 rounded-lg p-4 mt-3 space-y-3">
      <h4 className="text-sm font-semibold">{form.retailerId ? t.catalogEditProduct : t.catalogAddProduct}</h4>
      {form.retailerId && (
        <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.catalogProductRetailerId}: <span className="font-mono">{form.retailerId}</span></p>
      )}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <div className="sm:col-span-2">
          <label className={labelClass}>{t.catalogProductName}</label>
          <input className={inputClass} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
        </div>
        <div className="sm:col-span-2">
          <label className={labelClass}>{t.catalogProductDescription}</label>
          <textarea className={inputClass} rows={2} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />
        </div>
        <div>
          <label className={labelClass}>{t.catalogProductPrice}</label>
          <input className={inputClass} inputMode="decimal" value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })} />
        </div>
        <div>
          <label className={labelClass}>{t.catalogProductCurrency}</label>
          <input className={inputClass + " font-mono uppercase"} maxLength={3} value={form.currency} onChange={(e) => setForm({ ...form, currency: e.target.value })} />
        </div>
        <div>
          <label className={labelClass}>{t.catalogProductStock}</label>
          <input className={inputClass} inputMode="numeric" value={form.inventory} onChange={(e) => setForm({ ...form, inventory: e.target.value })} />
          <p className="text-[11px] text-zinc-500 dark:text-zinc-400 mt-1">{t.catalogProductStockHint}</p>
        </div>
        <div>
          <label className={labelClass}>{t.catalogProductCategory}</label>
          <input className={inputClass} maxLength={24} value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })} />
          <p className="text-[11px] text-zinc-500 dark:text-zinc-400 mt-1">{t.catalogProductCategoryHint}</p>
        </div>
        <div className="sm:col-span-2 flex items-center gap-3">
          {form.imageUrl ? (
            // eslint-disable-next-line @next/next/no-img-element
            <img src={form.imageUrl} alt="" className="h-14 w-14 rounded-lg object-cover border border-zinc-200 dark:border-zinc-700" />
          ) : (
            <div className="h-14 w-14 rounded-lg border border-dashed border-zinc-300 dark:border-zinc-700" />
          )}
          <div>
            <label className={labelClass}>{t.catalogProductImage}</label>
            <input ref={fileInput} type="file" accept="image/png,image/jpeg,image/webp,image/gif" className="hidden" onChange={(e) => handleImage(e.target.files?.[0])} />
            <button type="button" className={ghostButton} disabled={uploading} onClick={() => fileInput.current?.click()}>
              {uploading ? t.catalogProductImageUploading : t.catalogProductImagePick}
            </button>
          </div>
        </div>
        <label className="sm:col-span-2 inline-flex items-center gap-2 text-sm">
          <input type="checkbox" checked={form.available} onChange={(e) => setForm({ ...form, available: e.target.checked })} />
          {t.catalogProductAvailable}
        </label>
      </div>
      {formError && <p className="text-xs text-red-600 dark:text-red-400">{formError}</p>}
      <div className="flex gap-2">
        <button type="button" className={primaryButton} disabled={saving || uploading} onClick={handleSave}>
          {saving ? t.catalogProductSaving : t.catalogProductSave}
        </button>
        <button type="button" className={ghostButton} disabled={saving} onClick={() => setForm(null)}>{t.catalogProductCancel}</button>
      </div>
    </div>
  );

  return (
    <div className="bg-white dark:bg-zinc-900 rounded-xl border border-zinc-100 dark:border-zinc-800 p-6 mb-4">
      <h3 className="font-semibold mb-1">{t.catalogs}</h3>
      <p className="text-xs text-zinc-500 dark:text-zinc-400 mb-4">{t.catalogCardDesc}</p>

      {!loaded ? (
        <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.loading}</p>
      ) : !asset ? (
        <div className="space-y-3">
          <p className="text-sm text-zinc-500 dark:text-zinc-400">{t.noCatalogsYet}</p>
          <p className="text-xs text-zinc-500 dark:text-zinc-400">{t.catalogAttachIntro}</p>
          <div>
            <label className={labelClass}>{t.catalogExistingId}</label>
            <input className={inputClass + " font-mono"} value={catalogId} onChange={(e) => setCatalogId(e.target.value)} />
            <p className="text-[11px] text-zinc-500 dark:text-zinc-400 mt-1">{t.catalogExistingIdHint}</p>
          </div>
          <button type="button" className={primaryButton} disabled={busy || !botHasWhatsapp || !catalogId.trim()} onClick={handleAttach}>
            {busy ? t.catalogAttaching : t.catalogAttachAction}
          </button>
          <p className="text-xs text-zinc-400 dark:text-zinc-500">{t.catalogNoCatalogHint}</p>
        </div>
      ) : (
        <>
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <p className="text-sm font-medium text-zinc-700 dark:text-zinc-200">{asset.name}</p>
              <p className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">
                {t.catalogMetaId}: <span className="font-mono">{asset.catalog.metaCatalogId}</span>
              </p>
              <div className="mt-2 flex flex-wrap items-center gap-2">
                <span className={"text-[11px] px-2 py-0.5 rounded-full border " + (asset.catalog.wabaConnected
                  ? "border-[#25D366] text-green-700 dark:text-[#25D366]"
                  : "border-zinc-300 dark:border-zinc-700 text-zinc-500")}>
                  {asset.catalog.wabaConnected ? t.catalogWabaConnected : t.catalogWabaNotConnected}
                </span>
                <button type="button" className={ghostButton} disabled={busy || !botHasWhatsapp} onClick={handleCheckConnection}
                  aria-describedby={`catalog-connect-hint-${botId}`}>
                  {busy ? t.catalogChecking : t.catalogCheckConnection}
                </button>
              </div>
              <p id={`catalog-connect-hint-${botId}`} className="text-xs text-zinc-500 dark:text-zinc-400 mt-1">
                {!botHasWhatsapp ? t.catalogCheckNeedsWhatsapp : !asset.catalog.wabaConnected ? t.catalogWabaHowTo : null}
              </p>
              {connectError && <p className="text-xs text-red-600 dark:text-red-400 mt-1">{connectError}</p>}
            </div>
            <button type="button" onClick={handleDetach} disabled={busy}
              className="text-sm text-red-600 hover:text-red-700 dark:text-red-400 dark:hover:text-red-300 font-medium disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]">
              {t.catalogDetach}
            </button>
          </div>

          <div className="mt-5 flex items-center justify-between">
            <h4 className="text-sm font-semibold">{t.catalogProducts}</h4>
            <button type="button" className={primaryButton} onClick={openCreate} disabled={!!form}>{t.catalogAddProduct}</button>
          </div>
          {!form?.retailerId && editor}
          {!productsLoaded ? (
            <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-3">{t.loading}</p>
          ) : products.length === 0 ? (
            <p className="text-sm text-zinc-500 dark:text-zinc-400 mt-3">{t.catalogNoProducts}</p>
          ) : (
            <ul className="mt-3 divide-y divide-zinc-100 dark:divide-zinc-800">
              {products.map((p) => (
                <li key={p.retailerId} className="py-3">
                  <div className="flex flex-wrap items-center gap-3">
                    {p.imageUrl ? (
                      // eslint-disable-next-line @next/next/no-img-element
                      <img src={p.imageUrl} alt="" className="h-12 w-12 rounded-lg object-cover border border-zinc-200 dark:border-zinc-700 shrink-0" />
                    ) : (
                      <div className="h-12 w-12 rounded-lg border border-dashed border-zinc-300 dark:border-zinc-700 shrink-0" />
                    )}
                    <div className="min-w-0 flex-1 basis-40">
                      <p className="text-sm font-medium truncate">{p.name}</p>
                      <p className="text-xs text-zinc-500 dark:text-zinc-400 truncate">
                        {formatAmount(p.amountMinor, p.currency)}
                        {p.category ? ` · ${p.category}` : ""}
                        {" · "}
                        {p.inventory === null ? t.catalogStockUntracked : p.inventory === 0 ? t.catalogStockOut : p.inventory}
                      </p>
                    </div>
                    <div className="flex items-center gap-2 w-full sm:w-auto">
                      <label className="inline-flex items-center gap-1 text-xs shrink-0">
                        <input type="checkbox" checked={p.available} onChange={() => handleToggleAvailable(p)} />
                        {t.catalogProductAvailable}
                      </label>
                      <button type="button" className={ghostButton} onClick={() => openEdit(p)}>{t.catalogEditProduct}</button>
                      <button type="button" className="text-xs text-red-600 dark:text-red-400 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#25D366]" onClick={() => handleDelete(p)}>
                        {t.catalogProductDelete}
                      </button>
                    </div>
                  </div>
                  {rowError?.retailerId === p.retailerId && (
                    <p className="text-xs text-red-600 dark:text-red-400 mt-1">{rowError.message}</p>
                  )}
                  {form?.retailerId === p.retailerId && editor}
                </li>
              ))}
            </ul>
          )}
        </>
      )}
      {error && <p className="text-xs text-red-600 dark:text-red-400 mt-2">{error}</p>}
    </div>
  );
}
