import React, { useRef } from 'react';

const SFX_LEVELS = [
  { id: 'off', label: 'Mati' },
  { id: 'low', label: 'Sedikit' },
  { id: 'medium', label: 'Sedang' },
  { id: 'high', label: 'Banyak' },
];

export default function AudioPanel({
  audioConfig,
  onChangeAudioConfig,
  bgmList,
  uploadingBgm,
  onUploadBgm,
  onDeleteBgm,
}) {
  const fileRef = useRef(null);

  return (
    <div className="cc-text-panel">
      {/* BGM Selector & Upload */}
      <div className="cc-clip-group">
        <div className="cc-group-title">Musik Latar (BGM)</div>

        <input
          ref={fileRef}
          type="file"
          accept="audio/mpeg,audio/mp3,audio/wav,audio/ogg,audio/mp4,audio/*"
          hidden
          onChange={(e) => {
            const f = e.target.files?.[0];
            if (f) {
              e.target.value = '';
              onUploadBgm(f);
            }
          }}
        />

        <button
          type="button"
          className="cc-out-btn primary"
          disabled={uploadingBgm}
          onClick={() => fileRef.current?.click()}
        >
          {uploadingBgm ? 'Mengunggah lagu...' : '+ Upload Lagu (MP3 / WAV)'}
        </button>

        <div className="cc-bgm-list">
          <button
            type="button"
            className={`cc-mode-card ${!audioConfig.bgmFile ? 'active' : ''}`}
            onClick={() => onChangeAudioConfig({ bgmFile: '' })}
          >
            <strong>Tanpa Musik Latar</strong>
            <small>Hanya suara asli video</small>
          </button>

          {bgmList.map((item) => (
            <div
              key={item.name}
              role="button"
              tabIndex={0}
              className={`cc-bgm-item ${audioConfig.bgmFile === item.name ? 'active' : ''}`}
              onClick={() => onChangeAudioConfig({ bgmFile: item.name })}
              onKeyDown={(e) => {
                if (e.key === 'Enter') onChangeAudioConfig({ bgmFile: item.name });
              }}
            >
              <div className="cc-bgm-meta">
                <strong title={item.name}>{item.name}</strong>
                <small>BGM Lokal</small>
              </div>
              <button
                type="button"
                className="cc-media-del"
                title="Hapus BGM"
                onClick={(e) => {
                  e.stopPropagation();
                  onDeleteBgm(item.name);
                }}
              >
                ×
              </button>
            </div>
          ))}
        </div>
      </div>

      {/* BGM Volume */}
      {audioConfig.bgmFile && (
        <div className="cc-clip-group">
          <label className="cc-field">
            <div className="cc-field-row">
              <span>Volume Musik Latar</span>
              <strong>{audioConfig.bgmVolume}%</strong>
            </div>
            <input
              type="range"
              min={4}
              max={45}
              value={audioConfig.bgmVolume}
              onChange={(e) =>
                onChangeAudioConfig({ bgmVolume: Number(e.target.value) })
              }
            />
          </label>
        </div>
      )}

      {/* Auto SFX & Voice Normalization */}
      <div className="cc-clip-group">
        <div className="cc-group-title">Auto SFX &amp; Suara</div>
        <div className="cc-field">
          <span>Efek Suara Otomatis (Pop / Hook)</span>
          <div className="cc-seg-row">
            {SFX_LEVELS.map((s) => (
              <button
                key={s.id}
                type="button"
                className={`cc-seg-pill ${audioConfig.sfxLevel === s.id ? 'active' : ''}`}
                onClick={() => onChangeAudioConfig({ sfxLevel: s.id })}
              >
                {s.label}
              </button>
            ))}
          </div>
        </div>

        <label className="cc-check" style={{ marginTop: 4 }}>
          <input
            type="checkbox"
            checked={audioConfig.enableAudioNorm}
            onChange={(e) =>
              onChangeAudioConfig({ enableAudioNorm: e.target.checked })
            }
          />
          <span>Perjelas &amp; ratakan volume suara bicara</span>
        </label>
      </div>
    </div>
  );
}
