import { ApiError, errorText } from './api';

export type MoveType = 'RECEIPT' | 'ISSUE';

export function normalizeScanCode(raw: string | null | undefined): string {
  return String(raw ?? '').trim();
}

export async function lookupMaterialByCode<T = any>(
  rawCode: string | null | undefined,
  fetchByCode: (encodedCode: string) => Promise<T>,
): Promise<{ material: T | null; code: string; error: string }> {
  const code = normalizeScanCode(rawCode);
  if (!code) {
    return { material: null, code: '', error: 'Saisissez ou scannez un code-barres ou SKU.' };
  }
  try {
    const material = await fetchByCode(encodeURIComponent(code));
    return { material, code, error: '' };
  } catch (e: any) {
    if (e instanceof ApiError) {
      if (e.status === 404) {
        return { material: null, code, error: `Code inconnu : aucune matière trouvée pour « ${code} ».` };
      }
      if (e.status === 0) {
        return { material: null, code, error: 'Mode hors-ligne : impossible de joindre le serveur pour rechercher ce code.' };
      }
      return { material: null, code, error: errorText(e) };
    }
    const msg = String(e?.message ?? '');
    if (/network|fetch|offline|timeout/i.test(msg)) {
      return { material: null, code, error: 'Mode hors-ligne : impossible de joindre le serveur pour rechercher ce code.' };
    }
    return { material: null, code, error: errorText(e) };
  }
}

export function buildStockMovementPayload(
  material: { id?: string; materialId?: string } | null | undefined,
  type: MoveType,
  qtyInput: string | number,
  reason = 'Scan mobile',
) {
  const materialId = material?.id ?? material?.materialId;
  if (!materialId) throw new Error('Aucune matière sélectionnée.');
  const qty = Number(String(qtyInput ?? '').replace(',', '.').trim());
  if (!Number.isFinite(qty) || qty <= 0) throw new Error('Saisissez une quantité > 0.');
  return { materialId, type, quantity: qty, reason };
}

export function materialStockView(material: any, stocks: any[] | null | undefined) {
  const id = material?.id ?? material?.materialId;
  const match = (stocks ?? []).find(s => s.materialId === id);
  const onHand = Number(match?.onHand ?? material?.onHand ?? 0);
  const reserved = Number(match?.reserved ?? material?.reserved ?? 0);
  const available = match?.available != null ? Number(match.available) : Math.max(0, onHand - reserved);
  return {
    materialId: id,
    sku: material?.sku ?? match?.sku ?? '',
    barcode: material?.barcode ?? null,
    name: material?.name ?? match?.name ?? '',
    unit: material?.unit ?? match?.unit ?? '',
    minThreshold: material?.minThreshold ?? match?.minThreshold ?? 0,
    available,
    low: match?.low ?? available <= Number(material?.minThreshold ?? 0),
  };
}
