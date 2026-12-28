import React, { useState } from 'react';

export const DEFAULT_BRAND_CONFIG = {
  enableTitle: false,
  titleText: '',
  titleStyle: 'coral-pill',
  hookDuration: 3.5,
  accentColor: '#ff5b32',
  enableWatermark: false,
  watermarkText: '@MulaiNgeClip',
  wmPosition: 'bottom-center',
  wmOpacity: 85,
  enableProgressBar: false,
};

export const DEFAULT_SUB_CONFIG = {
  enabled: false,
  lang: 'auto',
  fontName: 'Montserrat ExtraBold',
  highlightFontMode: 'serif-italic',
  textCase: 'lower',
  wordsPerLine: 2,
  borderMode: 'outline',
  fontSize: 60,
  marginV: 440,
  primaryColor: '#ffffff',
  highlightColor: '#c8ff00',
  popAnimation: true,
  timeOffsetMs: 0,
};

export const SUB_PRESETS = [
  {
    id: 'hijau-stabilo',
    name: 'Hijau Stabilo',
    demo: 'hijau viral',
    fontName: 'Montserrat ExtraBold',
    highlightFontMode: 'serif-italic',
    textCase: 'lower',
    borderMode: 'outline',
    primaryColor: '#ffffff',
    highlightColor: '#c8ff00',
  },
  {
    id: 'kuning-viral',
    name: 'Kuning Viral',
    demo: 'KUNING VIRAL',
    fontName: 'Montserrat ExtraBold',
    highlightFontMode: 'sans-bold',
    textCase: 'upper',
    borderMode: 'outline',
    primaryColor: '#ffffff',
    highlightColor: '#ffe600',
  },
  {
    id: 'coral-studio',
    name: 'Coral Studio',
    demo: 'MULAI CLIP',
    fontName: 'Poppins ExtraBold',
    highlightFontMode: 'sans-bold',
    textCase: 'upper',
    borderMode: 'outline',
    primaryColor: '#ffffff',
    highlightColor: '#ff5b32',
  },
  {
    id: 'kotak-gelap',
    name: 'Kotak Gelap',
    demo: 'Kotak Gelap',
    fontName: 'Plus Jakarta Sans',
    highlightFontMode: 'sans-bold',
    textCase: 'title',
    borderMode: 'box',
    primaryColor: '#ffffff',
    highlightColor: '#ffe600',
  },
  {
    id: 'impact-tegas',
    name: 'Impact Tegas',
    demo: 'TEGAS PADAT',
    fontName: 'Anton',
    highlightFontMode: 'anton',
    textCase: 'upper',
    borderMode: 'outline',
    primaryColor: '#ffffff',
    highlightColor: '#00e5ff',
  },
  {
    id: 'bersih-minimal',
    name: 'Bersih Minimal',
    demo: 'Bersih Halus',
    fontName: 'Poppins ExtraBold',
    highlightFontMode: 'sans-bold',
    textCase: 'title',
    borderMode: 'plain',
    primaryColor: '#ffffff',
    highlightColor: '#ffffff',
  },
];

const SUB_LANGUAGES = [
  { value: 'auto', label: 'Deteksi Otomatis' },
  { value: 'id', label: 'Bahasa Indonesia' },
  { value: 'en', label: 'Bahasa Inggris' },
  { value: 'ms', label: 'Bahasa Melayu' },
  { value: 'ja', label: 'Jepang' },
  { value: 'ko', label: 'Korea' },
  { value: 'ar', label: 'Arab' },
  { value: 'zh-Hans', label: 'Mandarin' },
  { value: 'es', label: 'Spanyol' },
];

const SUB_FONTS = [
  'Montserrat ExtraBold',
  'Poppins ExtraBold',
  'Plus Jakarta Sans',
  'Anton',
  'Bebas Neue',
  'Oswald',
  'Bangers',
  'Space Grotesk',
  'Playfair Display',
];

export default function TextPanel({
  subConfig,
  onChangeSubConfig,
  brandConfig,
  onChangeBrandConfig,
  canLoadSubs,
  loadingSubCues,
  subError,
  customSubtitleCues,
  onLoadSubCues,
  onAddManualCue,
  onEditCueText,
  onClearCustomCues,
}) {
  const [subTab, setSubTab] = useState('subtitle'); // 'subtitle' | 'brand'

  return (
    <div className="cc-text-panel">
      <div className="cc-seg-row">
        <button
          type="button"
          className={`cc-seg-pill ${subTab === 'subtitle' ? 'active' : ''}`}
          onClick={() => setSubTab('subtitle')}
        >
          Subtitle
        </button>
        <button
          type="button"
          className={`cc-seg-pill ${subTab === 'brand' ? 'active' : ''}`}
          onClick={() => setSubTab('brand')}
        >
          Judul &amp; Watermark
        </button>
      </div>

      {subTab === 'brand' ? (
        <>
          <label className="cc-sub-master">
            <div>
              <strong>Judul di Atas Video</strong>
              <small>Hook teks di awal atau sepanjang klip</small>
            </div>
            <input
              type="checkbox"
              checked={brandConfig.enableTitle}
              onChange={(e) => onChangeBrandConfig({ enableTitle: e.target.checked })}
            />
          </label>

          {brandConfig.enableTitle && (
            <div className="cc-clip-group">
              <label className="cc-field">
                <span>Teks Judul</span>
                <input
                  type="text"
                  className="cc-text-input"
                  value={brandConfig.titleText}
                  onChange={(e) => onChangeBrandConfig({ titleText: e.target.value })}
                  placeholder="Tulis judul klip di sini..."
                />
              </label>

              <label className="cc-field">
                <span>Gaya Judul</span>
                <select
                  value={brandConfig.titleStyle}
                  onChange={(e) => onChangeBrandConfig({ titleStyle: e.target.value })}
                >
                  <option value="coral-pill">Kapsul Aksen</option>
                  <option value="yellow-hi">Kuning Stabilo</option>
                  <option value="white-box">Putih Bersih</option>
                  <option value="dark-box">Kotak Gelap</option>
                  <option value="minimal">Teks Minimalis</option>
                </select>
              </label>

              <label className="cc-field">
                <span>Durasi Tampil</span>
                <select
                  value={brandConfig.hookDuration}
                  onChange={(e) => onChangeBrandConfig({ hookDuration: Number(e.target.value) })}
                >
                  <option value={3.5}>3,5 Detik Awal</option>
                  <option value={5}>5 Detik Awal</option>
                  <option value={0}>Sepanjang Video</option>
                </select>
              </label>
            </div>
          )}

          <label className="cc-sub-master">
            <div>
              <strong>Watermark Akun</strong>
              <small>Tampilkan nama akun di video</small>
            </div>
            <input
              type="checkbox"
              checked={brandConfig.enableWatermark}
              onChange={(e) => onChangeBrandConfig({ enableWatermark: e.target.checked })}
            />
          </label>

          {brandConfig.enableWatermark && (
            <div className="cc-clip-group">
              <label className="cc-field">
                <span>Teks Watermark</span>
                <input
                  type="text"
                  className="cc-text-input"
                  value={brandConfig.watermarkText}
                  onChange={(e) => onChangeBrandConfig({ watermarkText: e.target.value })}
                  placeholder="@akun_kamu"
                />
              </label>

              <label className="cc-field">
                <span>Posisi</span>
                <select
                  value={brandConfig.wmPosition}
                  onChange={(e) => onChangeBrandConfig({ wmPosition: e.target.value })}
                >
                  <option value="bottom-center">Bawah Tengah</option>
                  <option value="bottom-right">Bawah Kanan</option>
                  <option value="top-left">Atas Kiri</option>
                  <option value="top-right">Atas Kanan</option>
                </select>
              </label>

              <label className="cc-field">
                <div className="cc-field-row">
                  <span>Opacity</span>
                  <strong>{brandConfig.wmOpacity}%</strong>
                </div>
                <input
                  type="range"
                  min={20}
                  max={100}
                  value={brandConfig.wmOpacity}
                  onChange={(e) => onChangeBrandConfig({ wmOpacity: Number(e.target.value) })}
                />
              </label>
            </div>
          )}

          <label className="cc-check">
            <input
              type="checkbox"
              checked={brandConfig.enableProgressBar}
              onChange={(e) => onChangeBrandConfig({ enableProgressBar: e.target.checked })}
            />
            <span>Garis progres warna di atas video</span>
          </label>
        </>
      ) : (
        <>
          {/* Master Enable Toggle */}
          <label className="cc-sub-master">
            <div>
              <strong>Auto Subtitle</strong>
              <small>Teks karaoke otomatis di video</small>
            </div>
            <input
              type="checkbox"
              checked={subConfig.enabled}
              onChange={(e) => onChangeSubConfig({ enabled: e.target.checked })}
            />
          </label>

      {subConfig.enabled && (
        <>
          {/* 1-Click Presets */}
          <div className="cc-clip-group">
            <div className="cc-group-title">Gaya Cepat</div>
            <div className="cc-sub-presets">
              {SUB_PRESETS.map((p) => {
                const isActive =
                  subConfig.fontName === p.fontName &&
                  subConfig.borderMode === p.borderMode &&
                  subConfig.highlightColor.toLowerCase() === p.highlightColor.toLowerCase();
                return (
                  <button
                    key={p.id}
                    type="button"
                    className={`cc-sub-preset-card ${isActive ? 'active' : ''}`}
                    onClick={() =>
                      onChangeSubConfig({
                        fontName: p.fontName,
                        highlightFontMode: p.highlightFontMode,
                        textCase: p.textCase,
                        borderMode: p.borderMode,
                        primaryColor: p.primaryColor,
                        highlightColor: p.highlightColor,
                      })
                    }
                  >
                    <span
                      className="cc-sub-demo"
                      style={{
                        color: p.highlightColor,
                        background: p.borderMode === 'box' ? 'rgba(0,0,0,0.75)' : 'transparent',
                      }}
                    >
                      {p.demo}
                    </span>
                    <small>{p.name}</small>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Language & Font */}
          <div className="cc-clip-group">
            <label className="cc-field">
              <span>Bahasa Video</span>
              <select
                value={subConfig.lang}
                onChange={(e) => onChangeSubConfig({ lang: e.target.value })}
              >
                {SUB_LANGUAGES.map((l) => (
                  <option key={l.value} value={l.value}>
                    {l.label}
                  </option>
                ))}
              </select>
            </label>

            <label className="cc-field">
              <span>Font Utama</span>
              <select
                value={subConfig.fontName}
                onChange={(e) => onChangeSubConfig({ fontName: e.target.value })}
              >
                {SUB_FONTS.map((f) => (
                  <option key={f} value={f}>
                    {f}
                  </option>
                ))}
              </select>
            </label>
          </div>

          {/* Case & Words Per Line */}
          <div className="cc-sub-row-2">
            <div className="cc-field">
              <span>Huruf</span>
              <div className="cc-seg-row">
                {[
                  { id: 'lower', label: 'aa' },
                  { id: 'upper', label: 'AA' },
                  { id: 'title', label: 'Aa' },
                ].map((c) => (
                  <button
                    key={c.id}
                    type="button"
                    className={`cc-seg-pill ${subConfig.textCase === c.id ? 'active' : ''}`}
                    onClick={() => onChangeSubConfig({ textCase: c.id })}
                  >
                    {c.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="cc-field">
              <span>Kata / Baris</span>
              <div className="cc-seg-row">
                {[1, 2, 3, 4].map((n) => (
                  <button
                    key={n}
                    type="button"
                    className={`cc-seg-pill ${subConfig.wordsPerLine === n ? 'active' : ''}`}
                    onClick={() => onChangeSubConfig({ wordsPerLine: n })}
                  >
                    {n}
                  </button>
                ))}
              </div>
            </div>
          </div>

          {/* Editable Subtitle Cues (YouTube & Manual) */}
          <div className="cc-clip-group">
            <div className="cc-group-title">Edit Teks Subtitle</div>
            <div style={{ display: 'flex', gap: 6 }}>
              <button
                type="button"
                className="cc-out-btn"
                style={{ flex: 1 }}
                disabled={!canLoadSubs || loadingSubCues}
                onClick={onLoadSubCues}
              >
                {loadingSubCues
                  ? 'Memuat subtitle...'
                  : canLoadSubs
                  ? 'Muat Transkrip YT'
                  : 'Khusus Video YT'}
              </button>
              <button
                type="button"
                className="cc-out-btn"
                onClick={onAddManualCue}
              >
                + Manual
              </button>
            </div>
            {subError && <div className="cc-error-box" style={{ marginTop: 6 }}>{subError}</div>}

            {customSubtitleCues && customSubtitleCues.length > 0 && (
              <div className="cc-cue-list">
                <div className="cc-cue-head">
                  <span>{customSubtitleCues.length} baris dimuat</span>
                  <button type="button" className="hm-clear-link" onClick={onClearCustomCues}>
                    Reset Otomatis
                  </button>
                </div>
                {customSubtitleCues.map((cue, idx) => (
                  <div key={idx} className="cc-cue-item">
                    <span>{(cue.startSec ?? 0).toFixed(1)}s</span>
                    <input
                      type="text"
                      value={cue.text || ''}
                      onChange={(e) => onEditCueText(idx, e.target.value)}
                    />
                  </div>
                ))}
              </div>
            )}
          </div>
        </>
      )}
        </>
      )}
    </div>
  );
}
