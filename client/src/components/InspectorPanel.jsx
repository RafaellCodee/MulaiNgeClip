import React from 'react';
import { getCropModeLabel } from './ClipPanel';

export default function InspectorPanel({
  activeNav,
  cropMode,
  gamingConfig,
  onChangeGamingConfig,
  splitConfig,
  onChangeSplitConfig,
  manualOffsetPct,
  onChangeManualOffset,
  subConfig,
  onChangeSubConfig,
  quality,
  onChangeQuality,
  enableSmartCut,
  onChangeSmartCut,
}) {
  if (activeNav === 'text') {
    return (
      <div className="cc-insp-stack">
        <div className="cc-insp-section">
          <div className="cc-insp-label">Status Subtitle</div>
          <div className="cc-insp-pill">
            {subConfig.enabled ? `Aktif • ${subConfig.fontName}` : 'Nonaktif'}
          </div>
        </div>

        {subConfig.enabled ? (
          <>
            <div className="cc-insp-section">
              <div className="cc-insp-label">Tampilan &amp; Gaya</div>
              <label className="cc-field">
                <span>Gaya Latar / Tepi</span>
                <select
                  value={subConfig.borderMode}
                  onChange={(e) => onChangeSubConfig({ borderMode: e.target.value })}
                >
                  <option value="outline">Garis Tepi Hitam (Outline)</option>
                  <option value="box">Kotak Gelap (Box)</option>
                  <option value="glow">Efek Cahaya (Glow)</option>
                  <option value="plain">Bersih (Plain White)</option>
                  <option value="subtract">Subtract Kontras</option>
                </select>
              </label>

              <label className="cc-field">
                <span>Gaya Kata Aktif</span>
                <select
                  value={subConfig.highlightFontMode}
                  onChange={(e) => onChangeSubConfig({ highlightFontMode: e.target.value })}
                >
                  <option value="serif-italic">Miring Estetik (Playfair)</option>
                  <option value="sans-bold">Sama Font Utama</option>
                  <option value="anton">Impact (Anton)</option>
                  <option value="bangers">Komik (Bangers)</option>
                </select>
              </label>

              <div className="cc-color-row">
                <label className="cc-field">
                  <span>Teks Biasa</span>
                  <input
                    type="color"
                    value={subConfig.primaryColor}
                    onChange={(e) => onChangeSubConfig({ primaryColor: e.target.value })}
                  />
                </label>
                <label className="cc-field">
                  <span>Kata Aktif</span>
                  <input
                    type="color"
                    value={subConfig.highlightColor}
                    onChange={(e) => onChangeSubConfig({ highlightColor: e.target.value })}
                  />
                </label>
              </div>
            </div>

            <div className="cc-insp-section">
              <div className="cc-insp-label">Ukuran &amp; Posisi</div>
              <label className="cc-field">
                <div className="cc-field-row">
                  <span>Ukuran Huruf</span>
                  <strong>{subConfig.fontSize}px</strong>
                </div>
                <input
                  type="range"
                  min={44}
                  max={82}
                  value={subConfig.fontSize}
                  onChange={(e) => onChangeSubConfig({ fontSize: Number(e.target.value) })}
                />
              </label>

              <label className="cc-field">
                <div className="cc-field-row">
                  <span>Posisi Vertikal</span>
                  <strong>{subConfig.marginV}</strong>
                </div>
                <div className="cc-seg-row" style={{ marginBottom: 4 }}>
                  {[
                    { label: 'Atas', val: 1380 },
                    { label: 'Tengah', val: 920 },
                    { label: 'Bawah', val: 440 },
                  ].map((p) => (
                    <button
                      key={p.val}
                      type="button"
                      className={`cc-seg-pill ${subConfig.marginV === p.val ? 'active' : ''}`}
                      onClick={() => onChangeSubConfig({ marginV: p.val })}
                    >
                      {p.label}
                    </button>
                  ))}
                </div>
                <input
                  type="range"
                  min={180}
                  max={1500}
                  value={subConfig.marginV}
                  onChange={(e) => onChangeSubConfig({ marginV: Number(e.target.value) })}
                />
              </label>

              <label className="cc-field">
                <div className="cc-field-row">
                  <span>Kalibrasi Waktu</span>
                  <strong>{subConfig.timeOffsetMs} ms</strong>
                </div>
                <input
                  type="range"
                  min={-600}
                  max={600}
                  step={25}
                  value={subConfig.timeOffsetMs}
                  onChange={(e) => onChangeSubConfig({ timeOffsetMs: Number(e.target.value) })}
                />
              </label>

              <label className="cc-check">
                <input
                  type="checkbox"
                  checked={subConfig.popAnimation}
                  onChange={(e) => onChangeSubConfig({ popAnimation: e.target.checked })}
                />
                <span>Animasi Pop per Kata</span>
              </label>
            </div>
          </>
        ) : (
          <div className="cc-empty-slot">
            <p>Aktifkan Auto Subtitle di panel kiri untuk mengatur gaya dan posisi teks.</p>
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="cc-insp-stack">
      <div className="cc-insp-section">
        <div className="cc-insp-label">Mode Klip Aktif</div>
        <div className="cc-insp-pill">{getCropModeLabel(cropMode)}</div>
      </div>

      {cropMode === 'gaming-split' && (
        <div className="cc-insp-section">
          <div className="cc-insp-label">Gaming &amp; Track Facecam</div>

          <label className="cc-field">
            <span>Layar Game</span>
            <select
              value={gamingConfig.gameAspect}
              onChange={(e) => onChangeGamingConfig({ gameAspect: e.target.value })}
            >
              <option value="4:3">4:3 Luas (Minim Kepotong)</option>
              <option value="16:9">16:9 Utuh (100% Lebar)</option>
              <option value="fill">Penuh Setengah Bawah</option>
            </select>
          </label>

          <label className="cc-field">
            <span>Track Facecam Streamer</span>
            <select
              value={gamingConfig.camCorner}
              onChange={(e) => onChangeGamingConfig({ camCorner: e.target.value })}
            >
              <option value="auto">Otomatis Deteksi Wajah</option>
              <option value="br">Pojok Kanan Bawah</option>
              <option value="bl">Pojok Kiri Bawah</option>
              <option value="tr">Pojok Kanan Atas</option>
              <option value="tl">Pojok Kiri Atas</option>
              <option value="custom">Atur X / Y Manual</option>
              <option value="none">Tanpa Facecam</option>
            </select>
          </label>

          <label className="cc-field">
            <div className="cc-field-row">
              <span>Geser Layar Game</span>
              <strong>{gamingConfig.gamePanX}%</strong>
            </div>
            <input
              type="range"
              min={0}
              max={100}
              value={gamingConfig.gamePanX}
              onChange={(e) => onChangeGamingConfig({ gamePanX: Number(e.target.value) })}
            />
          </label>

          {gamingConfig.camCorner !== 'none' && (
            <label className="cc-field">
              <div className="cc-field-row">
                <span>Besar Facecam</span>
                <strong>{gamingConfig.camSize}%</strong>
              </div>
              <input
                type="range"
                min={16}
                max={48}
                value={gamingConfig.camSize}
                onChange={(e) => onChangeGamingConfig({ camSize: Number(e.target.value) })}
              />
            </label>
          )}

          {gamingConfig.camCorner === 'custom' && (
            <>
              <label className="cc-field">
                <div className="cc-field-row">
                  <span>Posisi X Facecam</span>
                  <strong>{gamingConfig.camX}%</strong>
                </div>
                <input
                  type="range"
                  min={0}
                  max={100}
                  value={gamingConfig.camX}
                  onChange={(e) => onChangeGamingConfig({ camX: Number(e.target.value) })}
                />
              </label>
              <label className="cc-field">
                <div className="cc-field-row">
                  <span>Posisi Y Facecam</span>
                  <strong>{gamingConfig.camY}%</strong>
                </div>
                <input
                  type="range"
                  min={0}
                  max={100}
                  value={gamingConfig.camY}
                  onChange={(e) => onChangeGamingConfig({ camY: Number(e.target.value) })}
                />
              </label>
            </>
          )}
        </div>
      )}

      {cropMode === 'split-screen' && (
        <div className="cc-insp-section">
          <div className="cc-insp-label">Posisi Split Screen</div>
          <label className="cc-field">
            <div className="cc-field-row">
              <span>Layar Atas (Kiri / Kanan)</span>
              <strong>{splitConfig.topX}%</strong>
            </div>
            <input
              type="range"
              min={0}
              max={100}
              value={splitConfig.topX}
              onChange={(e) => onChangeSplitConfig({ topX: Number(e.target.value) })}
            />
          </label>
          <label className="cc-field">
            <div className="cc-field-row">
              <span>Layar Bawah (Kiri / Kanan)</span>
              <strong>{splitConfig.botX}%</strong>
            </div>
            <input
              type="range"
              min={0}
              max={100}
              value={splitConfig.botX}
              onChange={(e) => onChangeSplitConfig({ botX: Number(e.target.value) })}
            />
          </label>
        </div>
      )}

      {cropMode === 'manual' && (
        <div className="cc-insp-section">
          <div className="cc-insp-label">Posisi Crop Manual</div>
          <label className="cc-field">
            <div className="cc-field-row">
              <span>Geser Kiri / Kanan</span>
              <strong>{manualOffsetPct}%</strong>
            </div>
            <input
              type="range"
              min={0}
              max={100}
              value={manualOffsetPct}
              onChange={(e) => onChangeManualOffset(Number(e.target.value))}
            />
          </label>
        </div>
      )}

      <div className="cc-insp-section">
        <div className="cc-insp-label">Kualitas Export</div>
        <label className="cc-field">
          <span>Resolusi &amp; Kecepatan</span>
          <select value={quality} onChange={(e) => onChangeQuality(e.target.value)}>
            <option value="fast">720p Cepat (Disarankan untuk Termux)</option>
            <option value="balanced">1080p Full HD (Lebih Tajam)</option>
          </select>
        </label>

        <label className="cc-check">
          <input
            type="checkbox"
            checked={enableSmartCut}
            onChange={(e) => onChangeSmartCut(e.target.checked)}
          />
          <span>Potong pas di awal/akhir kalimat</span>
        </label>
      </div>
    </div>
  );
}
