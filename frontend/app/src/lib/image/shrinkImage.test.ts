import { afterEach, describe, expect, it, vi } from 'vitest';
import { shrinkImage, targetSize } from './shrinkImage';

describe('targetSize', () => {
  it('scales the long edge down to the cap, keeping the ratio', () => {
    expect(targetSize(4000, 3000, 2000)).toEqual({ width: 2000, height: 1500 });
    expect(targetSize(3000, 4000, 2000)).toEqual({ width: 1500, height: 2000 });
  });

  it('leaves an image already within the cap alone', () => {
    expect(targetSize(800, 600, 2000)).toEqual({ width: 800, height: 600 });
    expect(targetSize(2000, 2000, 2000)).toEqual({ width: 2000, height: 2000 });
  });
});

describe('shrinkImage', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('returns a PDF untouched without decoding it', async () => {
    const decode = vi.fn();
    vi.stubGlobal('createImageBitmap', decode);
    const pdf = new File(['%PDF'], 'card.pdf', { type: 'application/pdf' });
    expect(await shrinkImage(pdf)).toBe(pdf);
    expect(decode).not.toHaveBeenCalled();
  });

  it('returns an image already within the cap unchanged', async () => {
    const close = vi.fn();
    vi.stubGlobal('createImageBitmap', vi.fn().mockResolvedValue({ width: 800, height: 600, close }));
    const img = new File(['x'], 'card.jpg', { type: 'image/jpeg' });
    expect(await shrinkImage(img)).toBe(img);
    expect(close).toHaveBeenCalled();
  });
});
