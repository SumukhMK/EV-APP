const fs = require('node:fs');
const path = require('node:path');
const { buildSync } = require('esbuild');

module.exports = function buildReceiptViewer() {
  const root = path.resolve(__dirname, '..');
  const target = path.join(root, '.generated', 'receipt-viewer.html');
  const worker = fs.readFileSync(require.resolve('pdfjs-dist/legacy/build/pdf.worker.min.mjs'), 'utf8');
  const entry = `
    import { getDocument, GlobalWorkerOptions } from 'pdfjs-dist/legacy/build/pdf.mjs';
    GlobalWorkerOptions.workerSrc = URL.createObjectURL(new Blob([${JSON.stringify(worker)}], {type:'text/javascript'}));
    const send = type => window.ReactNativeWebView?.postMessage(JSON.stringify({type}));
    let started = false;
    async function receive(event) {
      if (started) return;
      let message;
      try { message = JSON.parse(event.data); } catch { return; }
      if (message.type !== 'receipt') return;
      started = true;
      try {
        const data = Uint8Array.from(atob(message.base64), ch => ch.charCodeAt(0));
        const pdf = await getDocument({data, isEvalSupported:false, useSystemFonts:true, useWasm:false}).promise;
        for(let number=1; number<=pdf.numPages; number++) {
          const page = await pdf.getPage(number);
          const unit = page.getViewport({scale:1});
          const viewport = page.getViewport({scale:document.documentElement.clientWidth/unit.width});
          const canvas = document.createElement('canvas');
          canvas.setAttribute('aria-label', 'Receipt page '+number);
          canvas.setAttribute('role','img');
          const ratio = Math.min(devicePixelRatio || 1, 2);
          canvas.width = Math.floor(viewport.width*ratio);
          canvas.height = Math.floor(viewport.height*ratio);
          canvas.style.width='100%'; canvas.style.height='auto';
          document.body.append(canvas);
          await page.render({canvasContext:canvas.getContext('2d'), viewport,
            transform:[ratio,0,0,ratio,0,0]}).promise;
        }
        send('rendered');
      } catch { send('error'); }
    }
    document.addEventListener('message',receive);
    window.addEventListener('message',receive);
    send('ready');
  `;
  const result = buildSync({ stdin: { contents: entry, resolveDir: root }, bundle:true,
    format:'iife', target:['chrome120','safari17'], minify:true, write:false });
  const script = result.outputFiles[0].text.replace(/<\/script/gi, '<\\/script');
  const reportErrors = "const fail=()=>window.ReactNativeWebView?.postMessage(JSON.stringify({type:'error'}));window.addEventListener('error',fail);window.addEventListener('unhandledrejection',fail);";
  const html = `<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=4"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline' blob:; worker-src blob:; style-src 'unsafe-inline'; img-src data: blob:; font-src data: blob:;"><style>html,body{margin:0;padding:0}canvas{display:block}</style></head><body><script>${reportErrors}</script><script>${script}</script></body></html>`;
  fs.mkdirSync(path.dirname(target), {recursive:true});
  if (!fs.existsSync(target) || fs.readFileSync(target,'utf8') !== html) fs.writeFileSync(target,html);
};
