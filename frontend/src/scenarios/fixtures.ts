// Archivos de prueba generados en el navegador: no hace falta tener nada en disco.

const PDF_TEXT =
  '%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n' +
  '3 0 obj<</Type/Page/MediaBox[0 0 200 100]/Parent 2 0 R>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n';

// PNG de 1×1 píxel.
const PNG_BASE64 = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==';

function base64ToBytes(base64: string): Uint8Array {
  const binary = atob(base64);
  return Uint8Array.from(binary, (c) => c.charCodeAt(0));
}

export const fixtures = {
  pdf: () => new File([PDF_TEXT], 'guia-de-carga.pdf', { type: 'application/pdf' }),
  png: () => new File([base64ToBytes(PNG_BASE64) as BlobPart], 'evidencia.png', { type: 'image/png' }),
  /** Texto plano disfrazado de PDF: extensión y Content-Type correctos, contenido no. */
  fakePdf: () => new File(['Esto no es un PDF, es texto.'], 'factura.pdf', { type: 'application/pdf' }),
  txt: () => new File(['hola'], 'notas.txt', { type: 'text/plain' }),
  pdfBytes: () => new TextEncoder().encode(PDF_TEXT),
};

export function sameBytes(a: ArrayBuffer | Uint8Array, b: ArrayBuffer | Uint8Array): boolean {
  const x = a instanceof Uint8Array ? a : new Uint8Array(a);
  const y = b instanceof Uint8Array ? b : new Uint8Array(b);
  return x.length === y.length && x.every((v, i) => v === y[i]);
}

/** Sufijo aleatorio para que los datos de cada ejecución no choquen con los anteriores. */
export function uniqueSuffix(): string {
  return `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`.toUpperCase();
}
