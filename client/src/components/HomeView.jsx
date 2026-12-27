import React, { useRef, useState } from 'react';
import { getCropModeLabel } from './ClipPanel';

function formatRelativeTime(ts) {
  if (!ts) return 'Baru saja';
  const diff = Math.max(0, Math.floor((Date.now() - ts) / 1000));
  if (diff < 60) return 'Baru saja';
  if (diff < 3600) return `${Math.floor(diff / 60)} mnt lalu`;
  if (diff < 86400) return `${Math.floor(diff / 3600)} jam lalu`;
  return new Date(ts).toLocaleDateString('id-ID', { day: 'numeric', month: 'short' });
}

function formatBytes(bytes) {
  const b = Number(bytes) || 0;
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(0)} KB`;
  if (b < 1024 * 1024 * 1024) return `${(b / (1024 * 1024)).toFixed(1)} MB`;
  return `${(b / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

function Icon({ d, size = 17 }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d={d} />
    </svg>
  );
}

const ICONS = {
  home: 'M3 10.5L12 3l9 7.5V20a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 20v-9.5zM9 21.5V14h6v7.5',
  folder: 'M3 7a2 2 0 0 1 2-2h4.5l2 2H19a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z',
  film: 'M4 5a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5zm5 4v6l5-3-5-3z',
  search: 'M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16zm10 2l-4.35-4.35',
  plus: 'M12 5v14M5 12h14',
  link: 'M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71',
  upload: 'M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M17 8l-5-5-5 5M12 3v12',
  scissors: 'M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm0 12a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm14-16L8.12 15.88M14.47 14.48L20 20M8.12 8.12L12 12',
  split: 'M4 5a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5zm0 7h16',
  gamepad: 'M6 12h4m-2-2v4m7-2h.01M18 10h.01M6 6h12a4 4 0 0 1 4 4v4a4 4 0 0 1-4 4H6a4 4 0 0 1-4-4v-4a4 4 0 0 1 4-4z',
  blur: 'M12 3a9 9 0 1 0 9 9 9 9 0 0 0-9-9zm0 4v10m-5-5h10',
  copy: 'M9 9h10v10H9V9zM5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1',
  trash: 'M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3',
  download: 'M12 3v12m0 0l-4-4m4 4l4-4M4 19h16',
  play: 'M8 5v14l11-7z',
};

const QUICK_TOOLS = [
  {
    id: 'face-track',
    icon: ICONS.scissors,
    title: 'Face Track',
    tag: 'Populer',
    desc: 'Otomatis ikuti wajah pembicara aktif ke 9:16',
    ratio: '9:16',
    cropMode: 'face-track',
  },
  {
    id: 'split-screen',
    icon: ICONS.split,
    title: 'Split Screen 2P',
    tag: 'Podcast',
    desc: 'Bagi 2 layar atas–bawah dengan posisi bebas',
    ratio: '9:16',
    cropMode: 'split-screen',
  },
  {
    id: 'gaming-split',
    icon: ICONS.gamepad,
    title: 'Gaming + Facecam',
    tag: 'Streamer',
    desc: 'Layar game 4:3/16:9 + auto track facecam',
    ratio: '9:16',
    cropMode: 'gaming-split',
  },
  {
    id: 'blur-bg',
    icon: ICONS.blur,
    title: 'Latar Blur Utuh',
    tag: 'Cepat',
    desc: 'Video penuh di tengah tanpa crop dengan blur',
    ratio: '9:16',
    cropMode: 'blur-bg',
  },
];

export default function HomeView({
  projects,
  outputs,
  storage,
  isReady,
  isTermux,
  onCreateProject,
  onQuickYoutube,
  onQuickUploadFile,
  onOpenProject,
  onDuplicateProject,
  onDeleteProject,
  onDeleteOutput,
  onSaveGallery,
  onClearCache,
}) {
  const [homeTab, setHomeTab] = useState('home'); // 'home' | 'projects' | 'exports'
  const [projFilter, setProjFilter] = useState('all'); // 'all' | 'youtube' | 'local'
  const [query, setQuery] = useState('');
  const [heroUrl, setHeroUrl] = useState('');
  const uploadRef = useRef(null);

  const cacheBytes = storage?.cache?.bytes || 0;
  const cachePct = Math.min(100, Math.round((cacheBytes / (1024 * 1024 * 1024)) * 100));

  const filteredProjects = projects.filter((p) => {
    const matchesQuery = (p.name || '').toLowerCase().includes(query.trim().toLowerCase());
    if (!matchesQuery) return false;
    if (projFilter === 'youtube') return p.mediaItems?.some((m) => m.type === 'youtube');
    if (projFilter === 'local') return p.mediaItems?.some((m) => m.type === 'local');
    return true;
  });

  const handleHeroSubmit = (e) => {
    e.preventDefault();
    const url = heroUrl.trim();
    if (!url) return;
    setHeroUrl('');
    onQuickYoutube(url);
  };

  return (
    <div className="hm-app">
      {/* LEFT SIDEBAR */}
      <aside className="hm-sidebar">
        <div className="hm-brand">
          <img
            src="/logo-mulaingeclip.png"
            alt="MulaiNgeClip"
            className="mnc-brand-svg"
          />
        </div>

        <div className="hm-ws-box">
          <span>Personal Workspace</span>
          <span className={`hm-ws-dot ${isReady ? 'ready' : ''}`} />
        </div>

        <button
          type="button"
          className="hm-btn-create-side"
          onClick={() => onCreateProject({ ratio: '9:16', cropMode: 'face-track' })}
        >
          <Icon d={ICONS.plus} size={16} />
          <span>Buat Klip Baru</span>
        </button>

        <nav className="hm-nav">
          <button
            type="button"
            className={`hm-nav-item ${homeTab === 'home' ? 'active' : ''}`}
            onClick={() => setHomeTab('home')}
          >
            <span className="hm-nav-left">
              <Icon d={ICONS.home} size={16} />
              <span>Beranda</span>
            </span>
          </button>

          <button
            type="button"
            className={`hm-nav-item ${homeTab === 'projects' ? 'active' : ''}`}
            onClick={() => setHomeTab('projects')}
          >
            <span className="hm-nav-left">
              <Icon d={ICONS.folder} size={16} />
              <span>Projek</span>
            </span>
            <span className="hm-count">{projects.length}</span>
          </button>

          <button
            type="button"
            className={`hm-nav-item ${homeTab === 'exports' ? 'active' : ''}`}
            onClick={() => setHomeTab('exports')}
          >
            <span className="hm-nav-left">
              <Icon d={ICONS.film} size={16} />
              <span>Hasil Export</span>
            </span>
            <span className="hm-count">{outputs.length}</span>
          </button>
        </nav>

        <div className="hm-sidebar-footer">
          <div className="hm-storage-box">
            <div className="hm-storage-top">
              <span>Cache Lokal</span>
              <strong>{formatBytes(cacheBytes)}</strong>
            </div>
            <div className="hm-storage-bar">
              <div className="hm-storage-fill" style={{ width: `${Math.max(4, cachePct)}%` }} />
            </div>
            <div className="hm-storage-foot">
              <small>Penyimpanan sementara</small>
              <button type="button" className="hm-clear-link" onClick={onClearCache}>
                Bersihkan
              </button>
            </div>
          </div>
        </div>
      </aside>

      {/* MAIN CONTENT AREA */}
      <main className="hm-main">
        {/* TOP HEADER */}
        <header className="hm-topbar">
          <div className="hm-search-box">
            <Icon d={ICONS.search} size={15} />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Cari projek, klip, atau hasil export..."
            />
          </div>

          <div className="hm-top-right" />
        </header>

        <div className="hm-scroll">
          {/* GREETING */}
          <div className="hm-greeting">
            <h1>Selamat datang di MulaiNgeClip</h1>
            <p>
              {outputs.length} klip siap diunduh • {projects.length} projek tersimpan di lokal
            </p>
          </div>

          {homeTab === 'home' && (
            <>
              {/* COMPACT HORIZONTAL HERO BAR */}
              <section className="hm-hero-bar">
                <h2>Ubah Video Panjang Jadi Klip Siap Upload</h2>

                <form className="hm-hero-bar-controls" onSubmit={handleHeroSubmit}>
                  <div className="hm-url-field">
                    <Icon d={ICONS.link} size={15} />
                    <input
                      type="url"
                      value={heroUrl}
                      onChange={(e) => setHeroUrl(e.target.value)}
                      placeholder="Tempel link video YouTube, TikTok, dll..."
                      autoComplete="off"
                    />
                    {heroUrl.trim() && (
                      <button type="submit" className="hm-url-go">
                        Ambil
                      </button>
                    )}
                  </div>

                  <input
                    ref={uploadRef}
                    type="file"
                    accept="video/mp4,video/*"
                    hidden
                    onChange={(e) => {
                      const f = e.target.files?.[0];
                      if (f) {
                        e.target.value = '';
                        onQuickUploadFile(f);
                      }
                    }}
                  />
                  <button
                    type="button"
                    className="hm-btn-upload"
                    onClick={() => uploadRef.current?.click()}
                  >
                    <Icon d={ICONS.upload} size={15} />
                    <span>Upload Video</span>
                  </button>
                </form>
              </section>

              {/* QUICK TOOLS (4-COLUMN GRID) */}
              <section className="hm-section">
                <div className="hm-section-head">
                  <div>
                    <h3>Quick Tools</h3>
                    <span className="hm-section-sub">Pilih mode untuk langsung mulai edit</span>
                  </div>
                </div>
                <div className="hm-tools-grid">
                  {QUICK_TOOLS.map((tool) => (
                    <button
                      key={tool.id}
                      type="button"
                      className="hm-tool-card"
                      onClick={() =>
                        onCreateProject({ ratio: tool.ratio, cropMode: tool.cropMode })
                      }
                    >
                      <div className="hm-tool-icon">
                        <Icon d={tool.icon} size={18} />
                      </div>
                      <div className="hm-tool-body">
                        <div className="hm-tool-top">
                          <strong>{tool.title}</strong>
                          <span className="hm-tool-tag">{tool.tag}</span>
                        </div>
                        <small>{tool.desc}</small>
                      </div>
                    </button>
                  ))}
                </div>
              </section>
            </>
          )}

          {/* RECENT / ALL PROJECTS */}
          {(homeTab === 'home' || homeTab === 'projects') && (
            <section className="hm-section">
              <div className="hm-section-bar">
                <div className="hm-section-left">
                  <h3>{homeTab === 'home' ? 'Projek Terakhir' : 'Semua Projek'}</h3>
                  <div className="hm-filter-pills">
                    {[
                      { id: 'all', label: `Semua (${projects.length})` },
                      { id: 'youtube', label: 'YouTube' },
                      { id: 'local', label: 'Perangkat' },
                    ].map((f) => (
                      <button
                        key={f.id}
                        type="button"
                        className={`hm-filter-pill ${projFilter === f.id ? 'active' : ''}`}
                        onClick={() => setProjFilter(f.id)}
                      >
                        {f.label}
                      </button>
                    ))}
                  </div>
                </div>

                {homeTab === 'home' && projects.length > 0 && (
                  <button
                    type="button"
                    className="hm-view-all"
                    onClick={() => setHomeTab('projects')}
                  >
                    Lihat Semua →
                  </button>
                )}
              </div>

              {filteredProjects.length === 0 ? (
                <div className="hm-empty-card">
                  <p>
                    {query.trim()
                      ? `Tidak ada projek dengan kata "${query}".`
                      : 'Belum ada projek. Tempel link YouTube di atas atau klik Buat Klip Baru!'}
                  </p>
                </div>
              ) : (
                <div className="hm-proj-grid">
                  {filteredProjects.map((proj) => {
                    const clipDur = Math.max(
                      1,
                      Math.round((proj.endSec || 30) - (proj.startSec || 0))
                    );
                    return (
                      <div
                        key={proj.id}
                        className="hm-proj-card"
                        onClick={() => onOpenProject(proj.id)}
                      >
                        <div className="hm-proj-thumb">
                          {proj.thumbnail ? (
                            <img src={proj.thumbnail} alt={proj.name} />
                          ) : (
                            <div className="hm-proj-placeholder">
                              <Icon d={ICONS.film} size={26} />
                            </div>
                          )}
                          <div className="hm-thumb-scrim" />
                          <span className="hm-pill-top">{getCropModeLabel(proj.cropMode || 'face-track')}</span>
                          <span className="hm-pill-ratio">{proj.ratio || '9:16'}</span>
                          <span className="hm-pill-dur">{clipDur}s</span>
                          <div className="hm-thumb-play">
                            <Icon d={ICONS.play} size={18} />
                          </div>
                        </div>

                        <div className="hm-proj-footer">
                          <div className="hm-proj-text">
                            <strong title={proj.name}>{proj.name || 'Projek Tanpa Judul'}</strong>
                            <small>{formatRelativeTime(proj.updatedAt)}</small>
                          </div>
                          <div
                            className="hm-proj-icon-actions"
                            onClick={(e) => e.stopPropagation()}
                          >
                            <button
                              type="button"
                              className="hm-icon-btn"
                              title="Duplikat"
                              onClick={() => onDuplicateProject(proj.id)}
                            >
                              <Icon d={ICONS.copy} size={13} />
                            </button>
                            <button
                              type="button"
                              className="hm-icon-btn danger"
                              title="Hapus"
                              onClick={() => onDeleteProject(proj.id)}
                            >
                              <Icon d={ICONS.trash} size={13} />
                            </button>
                          </div>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          )}

          {/* EXPORTS TAB */}
          {homeTab === 'exports' && (
            <section className="hm-section">
              <div className="hm-section-bar">
                <h3>Hasil Export ({outputs.length})</h3>
              </div>

              {outputs.length === 0 ? (
                <div className="hm-empty-card">
                  <p>Belum ada video yang selesai di-export.</p>
                </div>
              ) : (
                <div className="hm-proj-grid">
                  {outputs.map((item) => {
                    const url = `/outputs/${encodeURIComponent(item.name)}`;
                    return (
                      <div key={item.name} className="hm-proj-card static">
                        <div className="hm-proj-thumb">
                          <video src={url} controls preload="metadata" className="hm-out-vid" />
                        </div>
                        <div className="hm-proj-footer">
                          <div className="hm-proj-text">
                            <strong title={item.name}>{item.name}</strong>
                            <small>{formatBytes(item.sizeBytes || item.size)}</small>
                          </div>
                          <div className="hm-proj-icon-actions visible">
                            <a
                              href={url}
                              download={item.name}
                              className="hm-icon-btn accent"
                              title="Unduh MP4"
                            >
                              <Icon d={ICONS.download} size={13} />
                            </a>
                            {isTermux && (
                              <button
                                type="button"
                                className="hm-icon-btn"
                                title="Simpan ke Galeri HP"
                                onClick={() => onSaveGallery(item.name)}
                              >
                                <Icon d={ICONS.folder} size={13} />
                              </button>
                            )}
                            <button
                              type="button"
                              className="hm-icon-btn danger"
                              title="Hapus file"
                              onClick={() => onDeleteOutput(item.name)}
                            >
                              <Icon d={ICONS.trash} size={13} />
                            </button>
                          </div>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          )}
        </div>

        {/* MOBILE BOTTOM NAV BAR (CapCut Mobile Home) */}
        <nav className="hm-mobile-nav" aria-label="Navigasi HP">
          <button
            type="button"
            className={`hm-mnav-btn ${homeTab === 'home' ? 'active' : ''}`}
            onClick={() => setHomeTab('home')}
          >
            <Icon d={ICONS.home} size={19} />
            <span>Beranda</span>
          </button>
          <button
            type="button"
            className={`hm-mnav-btn ${homeTab === 'projects' ? 'active' : ''}`}
            onClick={() => setHomeTab('projects')}
          >
            <Icon d={ICONS.folder} size={19} />
            <span>Projek ({projects.length})</span>
          </button>
          <button
            type="button"
            className={`hm-mnav-btn ${homeTab === 'exports' ? 'active' : ''}`}
            onClick={() => setHomeTab('exports')}
          >
            <Icon d={ICONS.film} size={19} />
            <span>Hasil ({outputs.length})</span>
          </button>
        </nav>
      </main>
    </div>
  );
}
