import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearTokens } from './tokens';
import { parseChassis } from './scans.live';

const fetchMock = vi.fn();

beforeEach(() => {
  clearTokens();
  fetchMock.mockReset();
  fetchMock.mockResolvedValue({
    ok: true,
    status: 200,
    headers: new Headers(),
    json: async () => ({}),
  } as unknown as Response);
  vi.stubGlobal('fetch', fetchMock);
});
afterEach(() => vi.unstubAllGlobals());

describe('parseChassis (live)', () => {
  it('omits deviceSource for typed text', async () => {
    await parseChassis(['MD2A11CZ0NWA12345'], 'Zeal');
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toContain('/scans/chassis/parse?model=Zeal');
    expect(JSON.parse(init.body)).toEqual({ textLines: ['MD2A11CZ0NWA12345'] });
  });

  it('sends deviceSource OCR for a device read', async () => {
    await parseChassis(['MD2A11CZ0NWA12345'], undefined, 'OCR');
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
      textLines: ['MD2A11CZ0NWA12345'],
      deviceSource: 'OCR',
    });
  });
});
