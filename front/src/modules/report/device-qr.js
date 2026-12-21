import jsQR from 'jsqr';

export function deviceFromSearch(params) {
  const buildingId = params.get('buildingId');
  const roomId = params.get('roomId') ?? params.get('classId');
  const computerNumber = params.get('computerNumber') ?? params.get('computerNum');
  const identifiers = [buildingId, roomId, computerNumber];
  if (!identifiers.every(value => /^\d+$/.test(value ?? '') && Number.isSafeInteger(Number(value)) && Number(value) > 0)) {
    return null;
  }
  return new URLSearchParams({ buildingId, roomId, computerNumber });
}

export function deviceFromQr(text) {
  try {
    const url = new URL(text.trim(), window.location.origin);
    return ['https:', 'http:'].includes(url.protocol) ? deviceFromSearch(url.searchParams) : null;
  } catch {
    return null;
  }
}

export function createQrReader() {
  let detector;
  try {
    if (typeof window.BarcodeDetector === 'function') {
      detector = new window.BarcodeDetector({ formats: ['qr_code'] });
    }
  } catch {
    // Use the canvas decoder where native QR detection is unavailable.
  }
  const canvas = document.createElement('canvas');
  const context = canvas.getContext('2d', { willReadFrequently: true });

  return async function read(source, width, height, stillImage = false) {
    let recognized = false;
    if (detector) {
      try {
        const codes = await detector.detect(source);
        recognized = codes.length > 0;
        const device = codes.map(code => deviceFromQr(code.rawValue)).find(Boolean);
        if (device) return { device, recognized };
      } catch {
        // Some browsers expose the API but cannot decode this input.
      }
    }
    if (!context) return { device: null, recognized };

    const crops = stillImage
      ? [[width, height, 2400], [width, height, 1200]]
      : [[Math.round(width * 0.7), Math.round(height * 0.7), 960], [width, height, 1280]];
    for (const [cropWidth, cropHeight, limit] of crops) {
      const scale = Math.min(1, limit / Math.max(cropWidth, cropHeight));
      canvas.width = Math.max(1, Math.round(cropWidth * scale));
      canvas.height = Math.max(1, Math.round(cropHeight * scale));
      context.drawImage(source, (width - cropWidth) / 2, (height - cropHeight) / 2, cropWidth, cropHeight,
        0, 0, canvas.width, canvas.height);
      const pixels = context.getImageData(0, 0, canvas.width, canvas.height);
      const code = jsQR(pixels.data, pixels.width, pixels.height);
      if (!code) continue;
      recognized = true;
      const device = deviceFromQr(code.data);
      if (device) return { device, recognized };
    }
    return { device: null, recognized };
  };
}
