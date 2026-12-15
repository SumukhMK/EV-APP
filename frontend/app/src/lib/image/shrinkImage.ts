/**
 * Shrinks a phone photo before upload. A 12 MP camera JPEG is several MB and
 * the server rejects oversized images; a 2000 px long edge keeps the Aadhaar QR
 * decodable while cutting the upload to a few hundred KB.
 */

/** Size with the long edge capped at `maxEdge`, ratio kept; never enlarges. */
export function targetSize(width: number, height: number, maxEdge: number): { width: number; height: number } {
  const longest = Math.max(width, height);
  if (longest <= maxEdge) return { width, height };
  const scale = maxEdge / longest;
  return { width: Math.round(width * scale), height: Math.round(height * scale) };
}

/**
 * PDFs and images already within `maxEdge` come back as the same File. Anything
 * the browser cannot decode (HEIC on some browsers) also comes back unchanged,
 * so the server gives its own clear message rather than the upload failing here.
 */
export async function shrinkImage(file: File, maxEdge = 2000, quality = 0.85): Promise<File> {
  if (!file.type.startsWith('image/')) return file;

  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
  } catch {
    return file;
  }

  try {
    const { width, height } = targetSize(bitmap.width, bitmap.height, maxEdge);
    if (width === bitmap.width && height === bitmap.height) return file;

    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext('2d');
    if (!ctx) return file;
    ctx.drawImage(bitmap, 0, 0, width, height);

    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality));
    if (!blob) return file;
    return new File([blob], file.name.replace(/\.[^.]+$/, '') + '.jpg', { type: 'image/jpeg' });
  } finally {
    bitmap.close();
  }
}
