function getTargetHeight(aspectRatio, width = 1080) {
  if (aspectRatio === '1:1') return width;
  if (aspectRatio === '16:9') return Math.round((width * 9) / 16);
  return Math.round((width * 16) / 9);
}

function roundRect(ctx, x, y, w, h, r) {
  const rad = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + rad, y);
  ctx.arcTo(x + w, y, x + w, y + h, rad);
  ctx.arcTo(x + w, y + h, x, y + h, rad);
  ctx.arcTo(x, y + h, x, y, rad);
  ctx.arcTo(x, y, x + w, y, rad);
  ctx.closePath();
}

function wrapLines(ctx, text, maxW) {
  const words = String(text || '').trim().split(/\s+/).filter(Boolean);
  if (!words.length) return [];
  const lines = [];
  let cur = words[0];
  for (let i = 1; i < words.length; i++) {
    const test = `${cur} ${words[i]}`;
    if (ctx.measureText(test).width <= maxW) {
      cur = test;
    } else {
      lines.push(cur);
      cur = words[i];
    }
  }
  lines.push(cur);
  return lines.slice(0, 3);
}

export function exportHookTitlePng(brandConfig, aspectRatio) {
  const text = String(brandConfig?.titleText || '').trim();
  if (!brandConfig?.enableTitle || !text) return null;

  const w = 1080;
  const h = getTargetHeight(aspectRatio, w);
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');

  const style = brandConfig.titleStyle || 'coral-pill';
  const accent = brandConfig.accentColor || '#ff5b32';

  ctx.save();
  ctx.font = '800 48px "Montserrat ExtraBold", sans-serif';
  const lines = wrapLines(ctx, text, w * 0.82);
  const lh = 60;
  const maxW = Math.max(...lines.map((l) => ctx.measureText(l).width), 220);
  const boxW = maxW + 68;
  const boxH = lines.length * lh + 38;
  const cx = w / 2;
  const cy = Math.round(h * 0.14);
  const bx = cx - boxW / 2;
  const by = cy - boxH / 2;

  if (style === 'coral-pill' || style === 'yellow-hi') {
    roundRect(ctx, bx, by, boxW, boxH, 20);
    ctx.fillStyle = style === 'yellow-hi' ? '#ffe600' : accent;
    ctx.fill();
    ctx.fillStyle = style === 'yellow-hi' ? '#111111' : '#ffffff';
  } else if (style === 'white-box') {
    roundRect(ctx, bx, by, boxW, boxH, 18);
    ctx.fillStyle = '#ffffff';
    ctx.fill();
    ctx.fillStyle = '#111111';
  } else if (style === 'dark-box') {
    roundRect(ctx, bx, by, boxW, boxH, 18);
    ctx.fillStyle = 'rgba(14,16,22,0.88)';
    ctx.fill();
    ctx.lineWidth = 3;
    ctx.strokeStyle = accent;
    ctx.stroke();
    ctx.fillStyle = '#ffffff';
  } else {
    ctx.shadowColor = 'rgba(0,0,0,0.85)';
    ctx.shadowBlur = 14;
    ctx.fillStyle = '#ffffff';
  }

  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  const startY = cy - ((lines.length - 1) * lh) / 2;
  lines.forEach((line, i) => ctx.fillText(line, cx, startY + i * lh));
  ctx.restore();

  return canvas.toDataURL('image/png');
}

export function exportWatermarkOverlayPng(brandConfig, aspectRatio) {
  const text = String(brandConfig?.watermarkText || '').trim();
  const hasWm = Boolean(brandConfig?.enableWatermark && text);
  if (!hasWm) return null;

  const w = 1080;
  const h = getTargetHeight(aspectRatio, w);
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');

  const pos = brandConfig.wmPosition || 'bottom-center';
  let x = w * 0.5;
  let y = h * 0.91;
  let align = 'center';

  if (pos === 'top-left') {
    x = w * 0.08;
    y = h * 0.06;
    align = 'left';
  } else if (pos === 'top-right') {
    x = w * 0.92;
    y = h * 0.06;
    align = 'right';
  } else if (pos === 'bottom-right') {
    x = w * 0.92;
    y = h * 0.92;
    align = 'right';
  }

  ctx.save();
  ctx.globalAlpha = Math.max(0.15, Math.min(1, (Number(brandConfig.wmOpacity) || 85) / 100));
  ctx.font = '700 34px "Plus Jakarta Sans", sans-serif';
  ctx.textAlign = align;
  ctx.textBaseline = 'middle';
  ctx.lineWidth = 6;
  ctx.strokeStyle = 'rgba(0,0,0,0.75)';
  ctx.strokeText(text, x, y);
  ctx.fillStyle = '#ffffff';
  ctx.fillText(text, x, y);
  ctx.restore();

  return canvas.toDataURL('image/png');
}
