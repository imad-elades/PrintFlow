import { ApiError } from '../src/api';
import {
  buildStockMovementPayload,
  lookupMaterialByCode,
  materialStockView,
  normalizeScanCode,
} from '../src/stockScanUtil';

describe('stockScanUtil (barcode & QR lookup logic)', () => {
  test('normalizes whitespace and newlines from scanned codes', () => {
    expect(normalizeScanCode('  3760000123456\n ')).toBe('3760000123456');
    expect(normalizeScanCode(null)).toBe('');
  });

  test('resolves material by barcode or SKU and encodes path parameter', async () => {
    const mockFetch = jest.fn().mockResolvedValue({ id: 'mat-1', sku: 'INK-01', barcode: '3760000123456', name: 'Encre Cyan', unit: 'L' });
    const res = await lookupMaterialByCode(' 3760000123456 ', mockFetch);
    expect(mockFetch).toHaveBeenCalledWith('3760000123456');
    expect(res.error).toBe('');
    expect(res.material?.id).toBe('mat-1');

    const skuRes = await lookupMaterialByCode('INK/01', mockFetch);
    expect(mockFetch).toHaveBeenCalledWith('INK%2F01');
    expect(skuRes.material?.sku).toBe('INK-01');
  });

  test('handles empty code, 404 unknown code, and offline network errors cleanly', async () => {
    const emptyRes = await lookupMaterialByCode('   ', jest.fn());
    expect(emptyRes.material).toBeNull();
    expect(emptyRes.error).toContain('Saisissez');

    const notFound = await lookupMaterialByCode('NOPE-999', jest.fn().mockRejectedValue(new ApiError(404, 'Not Found')));
    expect(notFound.material).toBeNull();
    expect(notFound.error).toContain('Code inconnu');
    expect(notFound.error).toContain('NOPE-999');

    const offline = await lookupMaterialByCode('INK-01', jest.fn().mockRejectedValue(new ApiError(0, 'Connexion au serveur impossible.')));
    expect(offline.material).toBeNull();
    expect(offline.error).toContain('hors-ligne');
  });

  test('builds valid RECEIPT and ISSUE payloads and rejects invalid quantities', () => {
    expect(buildStockMovementPayload({ id: 'mat-1' }, 'RECEIPT', '12,5')).toEqual({
      materialId: 'mat-1',
      type: 'RECEIPT',
      quantity: 12.5,
      reason: 'Scan mobile',
    });
    expect(buildStockMovementPayload({ materialId: 'mat-2' }, 'ISSUE', 3)).toEqual({
      materialId: 'mat-2',
      type: 'ISSUE',
      quantity: 3,
      reason: 'Scan mobile',
    });
    expect(() => buildStockMovementPayload(null, 'RECEIPT', 1)).toThrow(/Aucune matière/);
    expect(() => buildStockMovementPayload({ id: 'mat-1' }, 'ISSUE', '0')).toThrow(/quantité > 0/);
    expect(() => buildStockMovementPayload({ id: 'mat-1' }, 'ISSUE', '-5')).toThrow(/quantité > 0/);
  });

  test('computes available stock from stock list or material onHand/reserved', () => {
    const v1 = materialStockView(
      { id: 'mat-1', sku: 'INK-01', barcode: '123', name: 'Encre', unit: 'L', minThreshold: 5, onHand: 20, reserved: 4 },
      [],
    );
    expect(v1.available).toBe(16);
    expect(v1.low).toBe(false);
    expect(v1.barcode).toBe('123');

    const v2 = materialStockView(
      { id: 'mat-1', sku: 'INK-01', name: 'Encre', unit: 'L', minThreshold: 5 },
      [{ materialId: 'mat-1', available: 2, low: true }],
    );
    expect(v2.available).toBe(2);
    expect(v2.low).toBe(true);
  });
});
