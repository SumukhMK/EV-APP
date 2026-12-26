import { getDocument, GlobalWorkerOptions } from 'pdfjs-dist/legacy/build/pdf.mjs';
import workerUrl from 'pdfjs-dist/legacy/build/pdf.worker.min.mjs?url';

GlobalWorkerOptions.workerSrc = workerUrl;

export async function renderReceiptPdf(pdf: Blob, target: HTMLDivElement, signal: AbortSignal) {
  const data = new Uint8Array(await pdf.arrayBuffer());
  signal.throwIfAborted();

  const loading = getDocument({ data, useSystemFonts: true, useWasm: false });
  try {
    const document = await loading.promise;
    const pages = window.document.createDocumentFragment();
    for (let number = 1; number <= document.numPages; number++) {
      signal.throwIfAborted();
      const page = await document.getPage(number);
      const viewport = page.getViewport({ scale: 2 });
      const canvas = window.document.createElement('canvas');
      canvas.width = viewport.width;
      canvas.height = viewport.height;
      canvas.setAttribute('role', 'img');
      canvas.setAttribute('aria-label', `Receipt page ${number}`);
      const render = page.render({ canvas, viewport });
      const cancel = () => render.cancel();
      signal.addEventListener('abort', cancel, { once: true });
      try {
        await render.promise;
      } finally {
        signal.removeEventListener('abort', cancel);
      }
      pages.append(canvas);
    }
    signal.throwIfAborted();
    target.replaceChildren(pages);
  } finally {
    await loading.destroy();
  }
}
