import React from 'react';

export const CLIP_GROUPS = [
  {
    title: 'Podcast & Pembicara',
    items: [
      { id: 'face-track', name: 'Face Track', desc: 'Otomatis ikuti pembicara aktif' },
      { id: 'auto-split', name: 'Auto 1/2/3+ Orang', desc: '1 org penuh • 2+ org bagi layar' },
      { id: 'group-stage', name: 'Grup 3+ Orang', desc: 'Atas grup lebar • Bawah zoom' },
    ],
  },
  {
    title: 'Split & Latar',
    items: [
      { id: 'split-screen', name: 'Split Screen', desc: 'Bagi 2 atas & bawah (2 orang)' },
      { id: 'blur-bg', name: 'Latar Blur', desc: 'Video utuh + latar belakang blur' },
      { id: 'center', name: 'Tengah Statis', desc: 'Potong tengah paling cepat' },
      { id: 'manual', name: 'Geser Manual', desc: 'Atur posisi crop kiri/kanan' },
    ],
  },
  {
    title: 'Gaming & Streamer',
    items: [
      { id: 'gaming-split', name: 'Gaming + Facecam', desc: 'Layar game 4:3/16:9 + track facecam' },
    ],
  },
];

export function getCropModeLabel(id) {
  for (const g of CLIP_GROUPS) {
    const found = g.items.find((i) => i.id === id);
    if (found) return found.name;
  }
  return id;
}

function formatClock(sec) {
  const s = Math.max(0, Math.floor(Number(sec) || 0));
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
}

export default function ClipPanel({
  cropMode,
  onSelectCropMode,
  suggestedClips = [],
  onApplySuggestedClip,
}) {
  return (
    <div className="cc-clip-panel">
      {CLIP_GROUPS.map((group) => (
        <div key={group.title} className="cc-clip-group">
          <div className="cc-group-title">{group.title}</div>
          <div className="cc-mode-list">
            {group.items.map((item) => (
              <button
                key={item.id}
                type="button"
                className={`cc-mode-card ${cropMode === item.id ? 'active' : ''}`}
                onClick={() => onSelectCropMode(item.id)}
              >
                <strong>{item.name}</strong>
                <small>{item.desc}</small>
              </button>
            ))}
          </div>
        </div>
      ))}

      {suggestedClips.length > 0 && (
        <div className="cc-clip-group">
          <div className="cc-group-title">Momen Rekomendasi ({suggestedClips.length})</div>
          <div className="cc-suggest-list">
            {suggestedClips.slice(0, 8).map((clip, idx) => (
              <button
                key={idx}
                type="button"
                className="cc-suggest-item"
                onClick={() => onApplySuggestedClip(clip)}
              >
                <span className="cc-suggest-time">
                  #{idx + 1} • {formatClock(clip.start)}–{formatClock(clip.end)}
                </span>
                <span className="cc-suggest-star">★ {clip.stars || 8}</span>
              </button>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
