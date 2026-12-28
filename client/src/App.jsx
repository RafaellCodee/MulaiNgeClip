import React, { useCallback, useEffect, useRef, useState } from 'react';
import TrimTimeline from './components/TrimTimeline';
import ClipPanel, { getCropModeLabel } from './components/ClipPanel';
import InspectorPanel from './components/InspectorPanel';
import TextPanel, { DEFAULT_BRAND_CONFIG, DEFAULT_SUB_CONFIG } from './components/TextPanel';
import AudioPanel from './components/AudioPanel';
import HomeView from './components/HomeView';
import { exportHookTitlePng, exportWatermarkOverlayPng } from './utils/overlayExport';

const DEFAULT_AUDIO_CONFIG = {
  bgmFile: '',
  bgmVolume: 14,
  sfxLevel: 'off',
  enableAudioNorm: true,
};

const PROJECTS_STORAGE_KEY = 'mulaingeclip_projects_v1';

function loadSavedProjects() {
  try {
    const raw = localStorage.getItem(PROJECTS_STORAGE_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function saveProjectsToStorage(list) {
  try {
    localStorage.setItem(PROJECTS_STORAGE_KEY, JSON.stringify(list));
  } catch {
    // Ignore storage quota errors
  }
}

const NAV_ITEMS = [
  { id: 'media', label: 'Media', icon: 'M4 5a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5zm4 3v8l6-4-6-4z' },
  { id: 'clip', label: 'Klip', icon: 'M6 4v16M18 4v16M6 8h12M6 16h12M10 12h4' },
  { id: 'text', label: 'Teks', icon: 'M5 6h14M12 6v13M9 19h6' },
  { id: 'audio', label: 'Audio', icon: 'M9 18V5l10-2v13M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zm10-2a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z' },
  { id: 'settings', label: 'Atur', mobileOnly: true, icon: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm7.4-1.5a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33h.08a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82v.08a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z' },
  { id: 'outputs', label: 'Hasil', icon: 'M4 7a2 2 0 0 1 2-2h4l2 2h6a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V7z' },
];

function NavIcon({ path }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <path d={path} />
    </svg>
  );
}

function formatTime(sec) {
  const s = Math.max(0, Math.floor(Number(sec) || 0));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = s % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
}

function formatBytes(bytes) {
  const b = Number(bytes) || 0;
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(0)} KB`;
  return `${(b / (1024 * 1024)).toFixed(1)} MB`;
}

function getProjectIdFromPath(pathname = window.location.pathname) {
  const m = String(pathname || '').match(/^\/project\/([a-zA-Z0-9_-]+)\/?$/);
  return m ? m[1] : null;
}

export default function App() {
  const initialProjects = loadSavedProjects();
  const initialUrlProjId = getProjectIdFromPath();
  const initialProj = initialUrlProjId
    ? initialProjects.find((p) => p.id === initialUrlProjId) || null
    : null;

  const [view, setView] = useState(initialProj ? 'editor' : 'home'); // 'home' | 'editor'
  const [showIntro, setShowIntro] = useState(!initialProj);
  const [projects, setProjects] = useState(initialProjects);
  const [currentProjectId, setCurrentProjectId] = useState(initialProj ? initialProj.id : null);

  const [activeNav, setActiveNav] = useState('media');
  const [mobileSheetOpen, setMobileSheetOpen] = useState(false);
  const [projectName, setProjectName] = useState(initialProj?.name || 'Projek Tanpa Judul');
  const [ratio, setRatio] = useState(initialProj?.ratio || '9:16');
  const [health, setHealth] = useState(null);

  // Media state
  const [ytUrl, setYtUrl] = useState('');
  const [loadingYt, setLoadingYt] = useState(false);
  const [ytProgress, setYtProgress] = useState({ pct: 0, stage: '' });
  const [uploadingLocal, setUploadingLocal] = useState(false);
  const [mediaItems, setMediaItems] = useState(
    Array.isArray(initialProj?.mediaItems) ? initialProj.mediaItems : []
  );
  const [activeMediaId, setActiveMediaId] = useState(initialProj?.activeMediaId || null);
  const [mediaError, setMediaError] = useState('');

  // Trim range state
  const [startSec, setStartSec] = useState(Number(initialProj?.startSec) || 0);
  const [endSec, setEndSec] = useState(Number(initialProj?.endSec) || 30);

  // Clip layout & export settings
  const [cropMode, setCropMode] = useState(initialProj?.cropMode || 'face-track');
  const [manualOffsetPct, setManualOffsetPct] = useState(
    Number(initialProj?.manualOffsetPct ?? 50)
  );
  const [splitConfig, setSplitConfig] = useState(
    initialProj?.splitConfig || { topX: 0, botX: 100 }
  );
  const [quality, setQuality] = useState(initialProj?.quality || 'fast');
  const [enableSmartCut, setEnableSmartCut] = useState(Boolean(initialProj?.enableSmartCut));
  const [subConfig, setSubConfig] = useState(
    initialProj?.subConfig ? { ...DEFAULT_SUB_CONFIG, ...initialProj.subConfig } : DEFAULT_SUB_CONFIG
  );
  const [brandConfig, setBrandConfig] = useState(
    initialProj?.brandConfig
      ? { ...DEFAULT_BRAND_CONFIG, ...initialProj.brandConfig }
      : DEFAULT_BRAND_CONFIG
  );
  const [audioConfig, setAudioConfig] = useState(
    initialProj?.audioConfig
      ? { ...DEFAULT_AUDIO_CONFIG, ...initialProj.audioConfig }
      : DEFAULT_AUDIO_CONFIG
  );
  const [bgmList, setBgmList] = useState([]);
  const [uploadingBgm, setUploadingBgm] = useState(false);
  const [loadingSubCues, setLoadingSubCues] = useState(false);
  const [subError, setSubError] = useState('');
  const [customSubtitleCues, setCustomSubtitleCues] = useState(null);
  const [customSubtitleWords, setCustomSubtitleWords] = useState(null);
  const [gamingConfig, setGamingConfig] = useState(
    initialProj?.gamingConfig || {
      gameAspect: '4:3',
      gamePanX: 50,
      camCorner: 'auto',
      camSize: 28,
      camX: 75,
      camY: 72,
    }
  );

  // Player playback state
  const videoRef = useRef(null);
  const videoBotRef = useRef(null);
  const fileInputRef = useRef(null);
  const [isPlaying, setIsPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(Number(initialProj?.startSec) || 0);

  // Export & Outputs state
  const [exportJob, setExportJob] = useState(null);
  const [exporting, setExporting] = useState(false);
  const [outputs, setOutputs] = useState([]);
  const [storage, setStorage] = useState(null);
  const sseRef = useRef(null);

  const refreshOutputs = useCallback(async () => {
    try {
      const res = await fetch('/api/outputs');
      if (res.ok) {
        const data = await res.json();
        setOutputs(data.items || []);
      }
    } catch {
      // Ignore
    }
  }, []);

  const refreshStorage = useCallback(async () => {
    try {
      const res = await fetch('/api/storage');
      if (res.ok) setStorage(await res.json());
    } catch {
      // Ignore
    }
  }, []);

  const refreshBgm = useCallback(async () => {
    try {
      const res = await fetch('/api/bgm');
      if (res.ok) {
        const data = await res.json();
        setBgmList(data.items || []);
      }
    } catch {
      // Ignore
    }
  }, []);

  const refreshMediaLibrary = useCallback(async () => {
    try {
      const res = await fetch('/api/media/library');
      if (!res.ok) return;
      const data = await res.json();
      const libItems = Array.isArray(data.items) ? data.items : [];
      if (libItems.length > 0) {
        setMediaItems((prev) => {
          const byKey = new Map();
          for (const m of prev) {
            byKey.set(m.localMediaFile || m.localVideoFile || m.localCacheFile || m.id, m);
          }
          for (const lm of libItems) {
            const k = lm.localMediaFile || lm.name || lm.id;
            if (!byKey.has(k)) byKey.set(k, lm);
          }
          return Array.from(byKey.values());
        });
      }
    } catch {
      // Ignore if running older server without /api/media/library
    }
  }, []);

  useEffect(() => {
    fetch('/api/health')
      .then((r) => (r.ok ? r.json() : null))
      .then((d) => d && setHealth(d))
      .catch(() => {});
    refreshOutputs();
    refreshStorage();
    refreshBgm();
    refreshMediaLibrary();
    return () => {
      if (sseRef.current) {
        if (typeof sseRef.current === 'function') sseRef.current();
        else sseRef.current.close?.();
      }
    };
  }, [refreshOutputs, refreshStorage, refreshBgm, refreshMediaLibrary]);

  const isReady = Boolean(health?.tools?.ffmpeg?.ok && health?.tools?.ytdlp?.ok);
  const isTermux = Boolean(health?.isTermux);
  const activeMedia = mediaItems.find((m) => m.id === activeMediaId) || null;

  // Auto-save current editor state into projects list
  useEffect(() => {
    if (view !== 'editor' || !currentProjectId) return;
    const persistableMedia = mediaItems.map((m) =>
      m.type === 'local' && m.localVideoFile
        ? { ...m, previewUrl: `/media/uploads/${encodeURIComponent(m.localVideoFile)}` }
        : m
    );
    const snapshot = {
      id: currentProjectId,
      name: projectName,
      ratio,
      cropMode,
      startSec,
      endSec,
      manualOffsetPct,
      splitConfig,
      gamingConfig,
      subConfig,
      brandConfig,
      audioConfig,
      quality,
      enableSmartCut,
      mediaItems: persistableMedia,
      activeMediaId,
      thumbnail: activeMedia?.thumbnail || '',
      updatedAt: Date.now(),
    };
    setProjects((prev) => {
      const exists = prev.some((p) => p.id === currentProjectId);
      const next = exists
        ? prev.map((p) => (p.id === currentProjectId ? snapshot : p))
        : [snapshot, ...prev];
      const sorted = [...next].sort((a, b) => (b.updatedAt || 0) - (a.updatedAt || 0));
      saveProjectsToStorage(sorted);
      return sorted;
    });
  }, [
    view,
    currentProjectId,
    projectName,
    ratio,
    cropMode,
    startSec,
    endSec,
    manualOffsetPct,
    splitConfig,
    gamingConfig,
    subConfig,
    brandConfig,
    audioConfig,
    quality,
    enableSmartCut,
    mediaItems,
    activeMediaId,
  ]);

  // If URL pointed to a non-existent project, normalize back to /
  useEffect(() => {
    if (initialUrlProjId && !initialProj) {
      window.history.replaceState(null, '', '/');
    }
  }, []);

  // Sync browser Back / Forward buttons with / and /project/:id
  useEffect(() => {
    const onPopState = () => {
      const pid = getProjectIdFromPath();
      if (!pid) {
        if (videoRef.current) videoRef.current.pause();
        if (videoBotRef.current) videoBotRef.current.pause();
        setIsPlaying(false);
        setView('home');
        return;
      }
      const saved = loadSavedProjects();
      const found = saved.find((p) => p.id === pid);
      if (found) {
        hydrateProjectIntoEditor(found, false);
      } else {
        window.history.replaceState(null, '', '/');
        setView('home');
      }
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  const hydrateProjectIntoEditor = (proj, pushUrl = true) => {
    setCurrentProjectId(proj.id);
    setProjectName(proj.name || 'Projek Tanpa Judul');
    setRatio(proj.ratio || '9:16');
    setCropMode(proj.cropMode || 'face-track');
    setStartSec(Number(proj.startSec) || 0);
    setEndSec(Number(proj.endSec) || 30);
    setManualOffsetPct(Number(proj.manualOffsetPct ?? 50));
    setSplitConfig(proj.splitConfig || { topX: 0, botX: 100 });
    setGamingConfig(
      proj.gamingConfig || {
        gameAspect: '4:3',
        gamePanX: 50,
        camCorner: 'auto',
        camSize: 28,
        camX: 75,
        camY: 72,
      }
    );
    setQuality(proj.quality || 'fast');
    setEnableSmartCut(Boolean(proj.enableSmartCut));
    setSubConfig(
      proj.subConfig ? { ...DEFAULT_SUB_CONFIG, ...proj.subConfig } : DEFAULT_SUB_CONFIG
    );
    setBrandConfig(
      proj.brandConfig ? { ...DEFAULT_BRAND_CONFIG, ...proj.brandConfig } : DEFAULT_BRAND_CONFIG
    );
    setAudioConfig(
      proj.audioConfig ? { ...DEFAULT_AUDIO_CONFIG, ...proj.audioConfig } : DEFAULT_AUDIO_CONFIG
    );
    setCustomSubtitleCues(null);
    setCustomSubtitleWords(null);
    setMediaItems(Array.isArray(proj.mediaItems) ? proj.mediaItems : []);
    setActiveMediaId(proj.activeMediaId || null);
    refreshMediaLibrary();
    setMediaError('');
    setCurrentTime(Number(proj.startSec) || 0);
    setIsPlaying(false);
    setActiveNav('media');
    setView('editor');
    if (pushUrl) {
      window.history.pushState(null, '', `/project/${encodeURIComponent(proj.id)}`);
    }
  };

  const handleCreateProject = ({ ratio: initRatio = '9:16', cropMode: initCrop = 'face-track' } = {}) => {
    const id = `proj_${Date.now()}`;
    const fresh = {
      id,
      name: 'Projek Tanpa Judul',
      ratio: initRatio,
      cropMode: initCrop,
      startSec: 0,
      endSec: 30,
      manualOffsetPct: 50,
      splitConfig: { topX: 0, botX: 100 },
      gamingConfig: {
        gameAspect: '4:3',
        gamePanX: 50,
        camCorner: 'auto',
        camSize: 28,
        camX: 75,
        camY: 72,
      },
      quality: 'fast',
      enableSmartCut: false,
      subConfig: DEFAULT_SUB_CONFIG,
      brandConfig: DEFAULT_BRAND_CONFIG,
      audioConfig: DEFAULT_AUDIO_CONFIG,
      mediaItems: [],
      activeMediaId: null,
      thumbnail: '',
      updatedAt: Date.now(),
    };
    setProjects((prev) => {
      const next = [fresh, ...prev];
      saveProjectsToStorage(next);
      return next;
    });
    hydrateProjectIntoEditor(fresh, true);
  };

  const handleOpenProject = (projId) => {
    const proj = projects.find((p) => p.id === projId);
    if (!proj) return;
    hydrateProjectIntoEditor(proj, true);
  };

  const handleDuplicateProject = (projId) => {
    const src = projects.find((p) => p.id === projId);
    if (!src) return;
    const copy = {
      ...src,
      id: `proj_${Date.now()}`,
      name: `${src.name || 'Projek'} (Salinan)`,
      updatedAt: Date.now(),
    };
    setProjects((prev) => {
      const next = [copy, ...prev];
      saveProjectsToStorage(next);
      return next;
    });
  };

  const handleDeleteProject = (projId) => {
    setProjects((prev) => {
      const next = prev.filter((p) => p.id !== projId);
      saveProjectsToStorage(next);
      return next;
    });
  };

  const selectMedia = (item) => {
    if (!item) {
      setActiveMediaId(null);
      setProjectName('Projek Tanpa Judul');
      setStartSec(0);
      setEndSec(30);
      setCurrentTime(0);
      setIsPlaying(false);
      return;
    }
    setActiveMediaId(item.id);
    setProjectName(item.title.slice(0, 36));
    const dur = Math.max(1, Number(item.duration) || 30);
    setStartSec(0);
    setEndSec(Math.min(30, dur));
    setCurrentTime(0);
    setIsPlaying(false);
  };

  const handleDeleteMedia = async (e, item) => {
    e.stopPropagation();
    if (item.type === 'local' && item.previewUrl?.startsWith('blob:')) {
      URL.revokeObjectURL(item.previewUrl);
    }
    const libName = item.localMediaFile || item.localVideoFile || item.localCacheFile;
    if (libName) {
      fetch(`/api/media/library/${encodeURIComponent(libName)}`, { method: 'DELETE' }).catch(() => {});
    }
    const remaining = mediaItems.filter((m) => m.id !== item.id);
    setMediaItems(remaining);
    if (activeMediaId === item.id) {
      selectMedia(remaining[0] || null);
    }
  };

  const handleInspectYoutube = async (e, overrideUrl = null) => {
    e?.preventDefault();
    const trimmed = String(overrideUrl ?? ytUrl).trim();
    if (!trimmed) return;
    setMediaError('');
    setLoadingYt(true);
    setYtProgress({ pct: 5, stage: 'Menghubungkan...' });
    try {
      const res = await fetch('/api/media/import-youtube', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ url: trimmed, maxHeight: 720 }),
      });

      if (!res.ok) {
        const errData = await res.json().catch(() => ({}));
        throw new Error(errData.error || 'Gagal mengunduh video YouTube.');
      }

      const reader = res.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';
      let importedMedia = null;

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        const lines = buffer.split('\n');
        buffer = lines.pop() || '';
        for (const line of lines) {
          if (!line.trim()) continue;
          const msg = JSON.parse(line);
          if (msg.type === 'progress') {
            setYtProgress({ pct: msg.progress || 0, stage: msg.stage || 'Mengunduh...' });
          } else if (msg.type === 'error') {
            throw new Error(msg.error || 'Gagal mengunduh video.');
          } else if (msg.type === 'done' && msg.media) {
            importedMedia = msg.media;
          }
        }
      }

      if (!importedMedia) throw new Error('Download selesai tanpa data media.');

      const item = { ...importedMedia, type: 'youtube' };
      setMediaItems((prev) => [item, ...prev.filter((m) => m.id !== item.id)]);
      selectMedia(item);
      setYtUrl('');
      refreshStorage();
    } catch (err) {
      setMediaError(err.message);
    } finally {
      setLoadingYt(false);
      setYtProgress({ pct: 0, stage: '' });
    }
  };

  const uploadLocalFile = async (file) => {
    if (!file) return;
    setMediaError('');
    setUploadingLocal(true);
    try {
      const previewUrl = URL.createObjectURL(file);
      const res = await fetch('/api/upload-video', {
        method: 'POST',
        headers: { 'x-file-name': encodeURIComponent(file.name) },
        body: file,
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || 'Gagal mengunggah video.');

      const item = {
        id: `local_${data.localVideoFile || Date.now()}`,
        type: 'local',
        localVideoFile: data.localVideoFile,
        localMediaFile: data.localMediaFile || data.localVideoFile,
        title: data.title || file.name,
        duration: Number(data.duration) || 0,
        previewUrl: data.previewUrl || previewUrl,
      };
      setMediaItems((prev) => [item, ...prev]);
      selectMedia(item);
      refreshStorage();
    } catch (err) {
      setMediaError(err.message);
    } finally {
      setUploadingLocal(false);
    }
  };

  const handleUploadDevice = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    e.target.value = '';
    await uploadLocalFile(file);
  };

  const handleQuickYoutube = (url) => {
    handleCreateProject({ ratio: '9:16', cropMode: 'face-track' });
    setTimeout(() => {
      handleInspectYoutube(null, url);
    }, 60);
  };

  const handleQuickUploadFile = (file) => {
    handleCreateProject({ ratio: '9:16', cropMode: 'face-track' });
    setTimeout(() => {
      uploadLocalFile(file);
    }, 60);
  };

  const handleClearCache = async () => {
    await fetch('/api/cache/clear', { method: 'POST' });
    refreshStorage();
  };

  const handleSeek = (sec) => {
    setCurrentTime(sec);
    if (videoRef.current) videoRef.current.currentTime = sec;
    if (videoBotRef.current) videoBotRef.current.currentTime = sec;
  };

  const togglePlay = () => {
    const vid = videoRef.current;
    if (!vid) return;
    if (vid.paused) {
      if (vid.currentTime < startSec || vid.currentTime >= endSec) {
        vid.currentTime = startSec;
        if (videoBotRef.current) videoBotRef.current.currentTime = startSec;
      }
      vid.play();
      if (videoBotRef.current) {
        videoBotRef.current.currentTime = vid.currentTime;
        videoBotRef.current.play().catch(() => {});
      }
      setIsPlaying(true);
    } else {
      vid.pause();
      if (videoBotRef.current) videoBotRef.current.pause();
      setIsPlaying(false);
    }
  };

  const handleLoadSubCues = async () => {
    if (!activeMedia?.url) return;
    setLoadingSubCues(true);
    setSubError('');
    try {
      const res = await fetch('/api/subtitles/preview', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          url: activeMedia.url,
          videoId: activeMedia.videoId,
          subLang: subConfig.lang,
          startSec: Math.floor(startSec),
          endSec: Math.ceil(endSec),
          wordsPerLine: subConfig.wordsPerLine,
          timeOffsetMs: subConfig.timeOffsetMs,
        }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || 'Subtitle tidak ditemukan.');
      if (!data.cues || data.cues.length === 0) {
        throw new Error('Tidak ada teks subtitle di rentang detik ini.');
      }
      setCustomSubtitleCues(data.cues);
      setCustomSubtitleWords(data.words || null);
    } catch (err) {
      setSubError(err.message);
    } finally {
      setLoadingSubCues(false);
    }
  };

  const handleAddManualCue = () => {
    setSubError('');
    setCustomSubtitleCues((prev) => {
      const list = Array.isArray(prev) ? [...prev] : [];
      const lastEnd = list.length > 0 ? Number(list[list.length - 1].endSec) || 0 : 0;
      const clipDur = Math.max(2, endSec - startSec);
      const nextStart = Math.min(clipDur - 0.5, lastEnd);
      const nextEnd = Math.min(clipDur, nextStart + 2.5);
      list.push({ startSec: nextStart, endSec: nextEnd, text: 'Teks subtitle baru' });
      return list;
    });
  };

  const handleUploadBgm = async (file) => {
    setUploadingBgm(true);
    try {
      const res = await fetch('/api/bgm/upload', {
        method: 'POST',
        headers: { 'x-file-name': encodeURIComponent(file.name) },
        body: file,
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || 'Gagal upload BGM.');
      setBgmList(data.items || []);
      setAudioConfig((prev) => ({ ...prev, bgmFile: data.uploaded || prev.bgmFile }));
    } catch (err) {
      setMediaError(err.message);
    } finally {
      setUploadingBgm(false);
    }
  };

  const handleDeleteBgm = async (name) => {
    const res = await fetch(`/api/bgm/${encodeURIComponent(name)}`, { method: 'DELETE' });
    if (res.ok) {
      const data = await res.json();
      setBgmList(data.items || []);
      if (audioConfig.bgmFile === name) {
        setAudioConfig((prev) => ({ ...prev, bgmFile: '' }));
      }
    }
  };

  const handleExport = async () => {
    if (!activeMedia) {
      setMediaError('Tambahkan video terlebih dahulu sebelum Export.');
      setActiveNav('media');
      return;
    }
    if (endSec <= startSec + 1) {
      setMediaError('Durasi potongan minimal 2 detik.');
      return;
    }

    setExporting(true);
    setExportJob({ status: 'queued', progress: 0, stage: 'Menyiapkan export...' });

    try {
      const payload = {
        url: activeMedia.url || '',
        videoId: activeMedia.videoId || undefined,
        localMediaFile: activeMedia.localMediaFile || null,
        localCacheFile: activeMedia.localCacheFile || null,
        localVideoFile: activeMedia.type === 'local' ? activeMedia.localVideoFile : null,
        clipTitle: projectName.trim() || activeMedia.title || 'clip',
        startSec: Math.floor(startSec),
        endSec: Math.ceil(endSec),
        aspectRatio: ratio,
        cropMode,
        gamingConfig,
        splitConfig,
        manualOffsetPct,
        quality,
        videoLook: 'none',
        enableSmartCut,
        partialDownload: false,
        enableSubs: subConfig.enabled,
        subLang: subConfig.lang,
        subStyle: {
          aspectRatio: ratio,
          fontName: subConfig.fontName,
          wordsPerLine: subConfig.wordsPerLine,
          textCase: subConfig.textCase,
          highlightFontMode: subConfig.highlightFontMode,
          fontSize: subConfig.fontSize,
          marginV: subConfig.marginV,
          borderMode: subConfig.borderMode,
          primaryColor: subConfig.primaryColor,
          highlightColor: subConfig.highlightColor,
          popAnimation: subConfig.popAnimation,
          timeOffsetMs: subConfig.timeOffsetMs,
        },
        customSubtitleCues,
        customSubtitleWords,
        overlayPngBase64: exportWatermarkOverlayPng(brandConfig, ratio),
        hookPngBase64: exportHookTitlePng(brandConfig, ratio),
        hookDuration: brandConfig.hookDuration,
        enableProgressBar: brandConfig.enableProgressBar,
        progressBarColor: brandConfig.accentColor || '#ff5b32',
        bgmFile: audioConfig.bgmFile || null,
        bgmVolume: (audioConfig.bgmVolume || 14) / 100,
        sfxLevel: audioConfig.sfxLevel || 'off',
        enableAudioNorm: audioConfig.enableAudioNorm,
      };

      const res = await fetch('/api/render', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || 'Gagal memulai export.');

      setExportJob(data.job);
      if (sseRef.current) {
        if (typeof sseRef.current === 'function') sseRef.current();
        else sseRef.current.close?.();
        sseRef.current = null;
      }

      let stopped = false;
      let timerId = null;
      const stopPolling = () => {
        stopped = true;
        if (timerId) clearTimeout(timerId);
      };
      sseRef.current = stopPolling;

      const pollJob = async () => {
        if (stopped) return;
        try {
          const jr = await fetch(`/api/jobs/${encodeURIComponent(data.jobId)}`, { cache: 'no-store' });
          if (jr.ok) {
            const job = await jr.json();
            if (!stopped) setExportJob(job);
            if (job.status === 'done' || job.status === 'error' || job.status === 'cancelled') {
              stopPolling();
              setExporting(false);
              if (job.status === 'done') {
                refreshOutputs();
              }
              return;
            }
          }
        } catch {
          // Retry on transient local error
        }
        if (!stopped) {
          timerId = setTimeout(pollJob, 450);
        }
      };

      timerId = setTimeout(pollJob, 250);
    } catch (err) {
      setExportJob({ status: 'error', progress: 0, stage: 'Gagal', error: err.message });
      setExporting(false);
    }
  };

  const handleCancelExport = async () => {
    if (!exportJob?.id) return;
    await fetch(`/api/jobs/${encodeURIComponent(exportJob.id)}/cancel`, { method: 'POST' });
  };

  const handleDeleteOutput = async (name) => {
    await fetch(`/api/outputs/${encodeURIComponent(name)}`, { method: 'DELETE' });
    refreshOutputs();
  };

  const handleSaveGallery = async (name) => {
    await fetch(`/api/outputs/${encodeURIComponent(name)}/save-gallery`, { method: 'POST' });
  };

  useEffect(() => {
    if (!showIntro) return;
    const t = setTimeout(() => setShowIntro(false), 3200);
    return () => clearTimeout(t);
  }, [showIntro]);

  if (view === 'home') {
    return (
      <>
        {showIntro && (
          <div className="mnc-intro-overlay" onClick={() => setShowIntro(false)}>
            <video
              src="/intro.webm"
              autoPlay
              muted
              playsInline
              className="mnc-intro-video"
              onEnded={() => setShowIntro(false)}
              onError={() => setShowIntro(false)}
            />
          </div>
        )}
        <HomeView
          projects={projects}
          outputs={outputs}
          storage={storage}
          isReady={isReady}
          isTermux={isTermux}
          onCreateProject={handleCreateProject}
          onQuickYoutube={handleQuickYoutube}
          onQuickUploadFile={handleQuickUploadFile}
          onOpenProject={handleOpenProject}
          onDuplicateProject={handleDuplicateProject}
          onDeleteProject={handleDeleteProject}
          onDeleteOutput={handleDeleteOutput}
          onSaveGallery={handleSaveGallery}
          onClearCache={handleClearCache}
        />
      </>
    );
  }

  return (
    <div className="cc-app">
      {/* TOP BAR */}
      <header className="cc-topbar">
        <div className="cc-top-left">
          <button
            type="button"
            className="cc-logo cc-logo-btn"
            title="Kembali ke Beranda"
            onClick={() => {
              if (videoRef.current) videoRef.current.pause();
              if (videoBotRef.current) videoBotRef.current.pause();
              setIsPlaying(false);
              window.history.pushState(null, '', '/');
              setView('home');
            }}
          >
            <img
              src="/logo-mulaingeclip.png"
              alt="MulaiNgeClip"
              className="mnc-brand-svg sm"
            />
          </button>
          <span className="cc-divider" />
          <input
            className="cc-project-input"
            value={projectName}
            onChange={(e) => setProjectName(e.target.value)}
            aria-label="Nama Projek"
          />
        </div>

        <div className="cc-top-center" />

        <div className="cc-top-right">
          <button
            type="button"
            className="cc-btn-export"
            disabled={exporting || !activeMedia}
            onClick={handleExport}
          >
            {exporting ? 'Exporting...' : 'Export'}
          </button>
        </div>
      </header>

      {/* MAIN 3-COLUMN FLOATING STUDIO LAYOUT */}
      <div className="cc-shell">
        {/* LEFT FULL-HEIGHT ICON RAIL (Bottom Bar on Mobile) */}
        <nav className="cc-rail cc-card" aria-label="Menu Studio">
          {NAV_ITEMS.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`cc-rail-btn ${item.mobileOnly ? 'cc-mobile-only' : ''} ${
                activeNav === item.id ? 'active' : ''
              }`}
              onClick={() => {
                if (activeNav === item.id && mobileSheetOpen) {
                  setMobileSheetOpen(false);
                } else {
                  setActiveNav(item.id);
                  setMobileSheetOpen(true);
                }
              }}
            >
              <NavIcon path={item.icon} />
              <span>
                {item.label}
                {item.id === 'outputs' && outputs.length > 0 ? ` (${outputs.length})` : ''}
              </span>
            </button>
          ))}
        </nav>

        {/* CENTER COLUMN: TOP (DRAWER + PLAYER) + BOTTOM (TIMELINE) */}
        <div className="cc-center-col">
          <div className="cc-upper-row">
            {/* LEFT DRAWER CARD (Slide-Up Bottom Sheet on Mobile) */}
            <aside className={`cc-drawer cc-card ${mobileSheetOpen ? 'mobile-open' : ''}`}>
              <div className="cc-panel-header cc-panel-header-row">
                <span>{NAV_ITEMS.find((i) => i.id === activeNav)?.label}</span>
                <button
                  type="button"
                  className="cc-sheet-close"
                  onClick={() => setMobileSheetOpen(false)}
                >
                  Selesai
                </button>
              </div>

              <div className="cc-drawer-body">
                {activeNav === 'media' ? (
                  <div className="cc-media-panel">
                    <form className="cc-yt-form" onSubmit={handleInspectYoutube}>
                      <input
                        type="url"
                        className="cc-yt-input"
                        value={ytUrl}
                        onChange={(e) => setYtUrl(e.target.value)}
                        placeholder="Tempel URL YouTube..."
                        autoComplete="off"
                      />
                      <button
                        type="submit"
                        className="cc-yt-btn"
                        disabled={loadingYt || !ytUrl.trim()}
                      >
                        {loadingYt ? '...' : 'Ambil'}
                      </button>
                    </form>

                    {loadingYt && (
                      <div className="cc-dl-progress">
                        <div className="cc-dl-row">
                          <span>{ytProgress.stage || 'Mengunduh...'}</span>
                          <strong>{ytProgress.pct}%</strong>
                        </div>
                        <div className="cc-dl-track">
                          <div className="cc-dl-fill" style={{ width: `${ytProgress.pct}%` }} />
                        </div>
                      </div>
                    )}

                    {mediaError && <div className="cc-media-error">{mediaError}</div>}

                    <div className="cc-media-list">
                      {mediaItems.length === 0 ? (
                        <div className="cc-media-hint">
                          <span>Belum ada media</span>
                          <small>Tempel URL YouTube di atas atau klik tombol + untuk ambil dari perangkat</small>
                        </div>
                      ) : (
                        mediaItems.map((item) => (
                          <div
                            key={item.id}
                            role="button"
                            tabIndex={0}
                            className={`cc-media-card ${activeMediaId === item.id ? 'active' : ''}`}
                            onClick={() => selectMedia(item)}
                            onKeyDown={(e) => {
                              if (e.key === 'Enter') selectMedia(item);
                            }}
                          >
                            <div className="cc-media-thumb">
                              {item.thumbnail ? (
                                <img src={item.thumbnail} alt={item.title} />
                              ) : (
                                <span>{item.type === 'local' ? 'MP4' : 'YT'}</span>
                              )}
                              <span className="cc-media-dur">{formatTime(item.duration).slice(3)}</span>
                            </div>
                            <div className="cc-media-info">
                              <strong>{item.title}</strong>
                              <small>{item.type === 'local' ? 'Perangkat' : 'YouTube'}</small>
                            </div>
                            <button
                              type="button"
                              className="cc-media-del"
                              title="Hapus media"
                              aria-label="Hapus media"
                              onClick={(e) => handleDeleteMedia(e, item)}
                            >
                              ×
                            </button>
                          </div>
                        ))
                      )}
                    </div>

                    <input
                      ref={fileInputRef}
                      type="file"
                      accept="video/mp4,video/*"
                      hidden
                      onChange={handleUploadDevice}
                    />
                    <button
                      type="button"
                      className="cc-fab-upload"
                      title="Tambah media dari perangkat"
                      aria-label="Tambah media dari perangkat"
                      disabled={uploadingLocal}
                      onClick={() => fileInputRef.current?.click()}
                    >
                      {uploadingLocal ? '…' : '+'}
                    </button>
                  </div>
                ) : activeNav === 'clip' ? (
                  <ClipPanel
                    cropMode={cropMode}
                    onSelectCropMode={setCropMode}
                    suggestedClips={activeMedia?.suggestedClips || []}
                    onApplySuggestedClip={(clip) => {
                      const s = Math.floor(clip.start || 0);
                      const e = Math.ceil(clip.end || s + 30);
                      setStartSec(s);
                      setEndSec(e);
                      handleSeek(s);
                    }}
                  />
                ) : activeNav === 'text' ? (
                  <TextPanel
                    subConfig={subConfig}
                    onChangeSubConfig={(patch) =>
                      setSubConfig((prev) => ({ ...prev, ...patch }))
                    }
                    brandConfig={brandConfig}
                    onChangeBrandConfig={(patch) =>
                      setBrandConfig((prev) => ({ ...prev, ...patch }))
                    }
                    canLoadSubs={Boolean(activeMedia?.url)}
                    loadingSubCues={loadingSubCues}
                    subError={subError}
                    customSubtitleCues={customSubtitleCues}
                    onLoadSubCues={handleLoadSubCues}
                    onAddManualCue={handleAddManualCue}
                    onEditCueText={(idx, text) =>
                      setCustomSubtitleCues((prev) =>
                        prev.map((c, i) => (i === idx ? { ...c, text } : c))
                      )
                    }
                    onClearCustomCues={() => {
                      setCustomSubtitleCues(null);
                      setCustomSubtitleWords(null);
                      setSubError('');
                    }}
                  />
                ) : activeNav === 'audio' ? (
                  <AudioPanel
                    audioConfig={audioConfig}
                    onChangeAudioConfig={(patch) =>
                      setAudioConfig((prev) => ({ ...prev, ...patch }))
                    }
                    bgmList={bgmList}
                    uploadingBgm={uploadingBgm}
                    onUploadBgm={handleUploadBgm}
                    onDeleteBgm={handleDeleteBgm}
                  />
                ) : activeNav === 'settings' ? (
                  <InspectorPanel
                    activeNav={subConfig.enabled ? 'text' : 'clip'}
                    cropMode={cropMode}
                    gamingConfig={gamingConfig}
                    onChangeGamingConfig={(patch) =>
                      setGamingConfig((prev) => ({ ...prev, ...patch }))
                    }
                    splitConfig={splitConfig}
                    onChangeSplitConfig={(patch) =>
                      setSplitConfig((prev) => ({ ...prev, ...patch }))
                    }
                    manualOffsetPct={manualOffsetPct}
                    onChangeManualOffset={setManualOffsetPct}
                    subConfig={subConfig}
                    onChangeSubConfig={(patch) =>
                      setSubConfig((prev) => ({ ...prev, ...patch }))
                    }
                    quality={quality}
                    onChangeQuality={setQuality}
                    enableSmartCut={enableSmartCut}
                    onChangeSmartCut={setEnableSmartCut}
                  />
                ) : activeNav === 'outputs' ? (
                  <div className="cc-outputs-panel">
                    {outputs.length === 0 ? (
                      <div className="cc-empty-slot">
                        <p>Belum ada hasil export.</p>
                        <small>Atur potongan di timeline lalu klik tombol Export di kanan atas.</small>
                      </div>
                    ) : (
                      outputs.map((item) => {
                        const url = `/outputs/${encodeURIComponent(item.name)}`;
                        return (
                          <div key={item.name} className="cc-out-card">
                            <video src={url} controls preload="metadata" className="cc-out-video" />
                            <div className="cc-out-info">
                              <strong title={item.name}>{item.name}</strong>
                              <small>{formatBytes(item.sizeBytes || item.size)}</small>
                            </div>
                            <div className="cc-out-actions">
                              <a href={url} download={item.name} className="cc-out-btn primary">
                                Unduh
                              </a>
                              {isTermux && (
                                <button
                                  type="button"
                                  className="cc-out-btn"
                                  onClick={() => handleSaveGallery(item.name)}
                                >
                                  Galeri
                                </button>
                              )}
                              <button
                                type="button"
                                className="cc-out-btn danger"
                                onClick={() => handleDeleteOutput(item.name)}
                              >
                                Hapus
                              </button>
                            </div>
                          </div>
                        );
                      })
                    )}
                  </div>
                ) : (
                  <div className="cc-empty-slot">
                    <p>Panel <strong>{NAV_ITEMS.find((i) => i.id === activeNav)?.label}</strong> siap diisi fitur sesuai arahanmu.</p>
                  </div>
                )}
              </div>
            </aside>

            {/* CENTER PLAYER CARD */}
            <main className="cc-player-area cc-card">
              <div className="cc-player-header">
                <span className="cc-player-badge">
                  {ratio} • {getCropModeLabel(cropMode)}
                </span>
              </div>

              <div className="cc-stage-wrap">
                <div className={`cc-stage ratio-${ratio.replace(':', '-')} ${cropMode === 'blur-bg' ? 'mode-blur' : ''}`}>
                  {activeMedia?.previewUrl ? (
                    cropMode === 'split-screen' ? (
                      <div className="cc-split-preview" onClick={togglePlay}>
                        <video
                          key={`${activeMedia.id}_top`}
                          ref={videoRef}
                          src={activeMedia.previewUrl}
                          className="cc-split-vid"
                          style={{ objectPosition: `${splitConfig.topX}% center` }}
                          playsInline
                          onTimeUpdate={(e) => {
                            const t = e.currentTarget.currentTime;
                            setCurrentTime(t);
                            if (t >= endSec && !e.currentTarget.paused) {
                              e.currentTarget.pause();
                              if (videoBotRef.current) videoBotRef.current.pause();
                              setIsPlaying(false);
                            }
                          }}
                          onEnded={() => {
                            if (videoBotRef.current) videoBotRef.current.pause();
                            setIsPlaying(false);
                          }}
                        />
                        <div className="cc-split-divider" />
                        <video
                          key={`${activeMedia.id}_bot`}
                          ref={videoBotRef}
                          src={activeMedia.previewUrl}
                          className="cc-split-vid"
                          style={{ objectPosition: `${splitConfig.botX}% center` }}
                          muted
                          playsInline
                        />
                      </div>
                    ) : (
                      <video
                        key={activeMedia.id}
                        ref={videoRef}
                        src={activeMedia.previewUrl}
                        className="cc-stage-video"
                        style={
                          cropMode === 'blur-bg'
                            ? { objectFit: 'contain' }
                            : cropMode === 'manual'
                            ? { objectFit: 'cover', objectPosition: `${manualOffsetPct}% center` }
                            : { objectFit: 'cover' }
                        }
                        playsInline
                        onTimeUpdate={(e) => {
                          const t = e.currentTarget.currentTime;
                          setCurrentTime(t);
                          if (t >= endSec && !e.currentTarget.paused) {
                            e.currentTarget.pause();
                            setIsPlaying(false);
                          }
                        }}
                        onEnded={() => setIsPlaying(false)}
                        onClick={togglePlay}
                      />
                    )
                  ) : (
                    <div className="cc-stage-placeholder">
                      <span>Preview Video</span>
                      <small>{ratio}</small>
                    </div>
                  )}

                  {/* Live Progress Bar Overlay */}
                  {brandConfig.enableProgressBar && (
                    <div className="cc-live-prog">
                      <div style={{ width: '42%', background: brandConfig.accentColor || '#ff5b32' }} />
                    </div>
                  )}

                  {/* Live Title Hook Overlay */}
                  {brandConfig.enableTitle && brandConfig.titleText.trim() && (
                    <div className={`cc-live-title style-${brandConfig.titleStyle}`}>
                      <span>{brandConfig.titleText}</span>
                    </div>
                  )}

                  {/* Live Watermark Overlay */}
                  {brandConfig.enableWatermark && brandConfig.watermarkText.trim() && (
                    <div
                      className={`cc-live-wm pos-${brandConfig.wmPosition}`}
                      style={{ opacity: (brandConfig.wmOpacity || 85) / 100 }}
                    >
                      {brandConfig.watermarkText}
                    </div>
                  )}

                  {/* Live Subtitle Preview Overlay */}
                  {subConfig.enabled && (
                    <div
                      className={`cc-live-sub mode-${subConfig.borderMode}`}
                      style={{
                        bottom: `${Math.max(4, Math.min(86, (subConfig.marginV / 1920) * 100))}%`,
                        fontFamily: `"${subConfig.fontName}", sans-serif`,
                        fontSize: `${Math.max(12, Math.round(subConfig.fontSize * 0.32))}px`,
                      }}
                    >
                      <span
                        className="cc-live-sub-pill"
                        style={
                          subConfig.borderMode === 'subtract'
                            ? { background: subConfig.highlightColor, color: '#111' }
                            : undefined
                        }
                      >
                        <span style={{ color: subConfig.borderMode === 'subtract' ? '#111' : subConfig.primaryColor }}>
                          {subConfig.textCase === 'upper'
                            ? 'CONTOH '
                            : subConfig.textCase === 'title'
                            ? 'Contoh '
                            : 'contoh '}
                        </span>
                        <span
                          style={{
                            color: subConfig.borderMode === 'subtract' ? '#111' : subConfig.highlightColor,
                            fontStyle: subConfig.highlightFontMode === 'serif-italic' ? 'italic' : 'normal',
                          }}
                        >
                          {subConfig.textCase === 'upper'
                            ? 'SUBTITLE'
                            : subConfig.textCase === 'title'
                            ? 'Subtitle'
                            : 'subtitle'}
                        </span>
                      </span>
                    </div>
                  )}
                </div>
              </div>

              <div className="cc-transport">
                <div className="cc-timecode">
                  <span className="active">{formatTime(currentTime)}</span>
                  <span> / {formatTime(activeMedia?.duration || 30)}</span>
                </div>

                <div className="cc-transport-center">
                  <button
                    type="button"
                    className="cc-play-btn"
                    aria-label={isPlaying ? 'Jeda' : 'Putar'}
                    onClick={togglePlay}
                  >
                    {isPlaying ? '❚❚' : '▶'}
                  </button>
                </div>

                <div className="cc-transport-right">
                  <select
                    className="cc-ratio-select"
                    value={ratio}
                    onChange={(e) => setRatio(e.target.value)}
                    aria-label="Rasio Output"
                    title="Rasio Output Klip"
                  >
                    <option value="9:16">Output 9:16</option>
                    <option value="1:1">Output 1:1</option>
                    <option value="16:9">Output 16:9</option>
                  </select>
                </div>
              </div>
            </main>
          </div>

          {/* BOTTOM TIMELINE CARD (under Drawer + Player) */}
          <TrimTimeline
            activeMedia={activeMedia}
            startSec={startSec}
            endSec={endSec}
            currentTime={currentTime}
            onChangeRange={(s, e) => {
              setStartSec(s);
              setEndSec(e);
            }}
            onSeek={handleSeek}
          />
        </div>

        {/* RIGHT FULL-HEIGHT INSPECTOR CARD */}
        <aside className="cc-inspector cc-card">
          <div className="cc-panel-header">
            <span>Pengaturan</span>
          </div>
          <div className="cc-inspector-body">
            <InspectorPanel
              activeNav={activeNav}
              cropMode={cropMode}
              gamingConfig={gamingConfig}
              onChangeGamingConfig={(patch) =>
                setGamingConfig((prev) => ({ ...prev, ...patch }))
              }
              splitConfig={splitConfig}
              onChangeSplitConfig={(patch) =>
                setSplitConfig((prev) => ({ ...prev, ...patch }))
              }
              manualOffsetPct={manualOffsetPct}
              onChangeManualOffset={setManualOffsetPct}
              subConfig={subConfig}
              onChangeSubConfig={(patch) =>
                setSubConfig((prev) => ({ ...prev, ...patch }))
              }
              quality={quality}
              onChangeQuality={setQuality}
              enableSmartCut={enableSmartCut}
              onChangeSmartCut={setEnableSmartCut}
            />
          </div>
        </aside>
      </div>

      {/* EXPORT PROGRESS & RESULT PREVIEW MODAL */}
      {exportJob && (() => {
        const outName =
          typeof exportJob.outputFile === 'string'
            ? exportJob.outputFile
            : exportJob.outputFile?.name || '';
        const outUrl =
          exportJob.outputFile?.url ||
          (outName ? `/outputs/${encodeURIComponent(outName)}` : '');
        return (
        <div className="cc-modal-backdrop">
          <div className="cc-modal cc-modal-wide">
            <div className="cc-modal-head">
              <strong>
                {exportJob.status === 'done'
                  ? 'Export Selesai!'
                  : exportJob.status === 'error'
                  ? 'Export Gagal'
                  : 'Mengekspor Video...'}
              </strong>
              {!exporting && (
                <button
                  type="button"
                  className="cc-modal-close"
                  onClick={() => setExportJob(null)}
                >
                  ×
                </button>
              )}
            </div>

            {/* Result Video Player when Done, or Export Preview Summary while Rendering */}
            {exportJob.status === 'done' && outUrl ? (
              <div className="cc-modal-player">
                <video
                  key={outUrl}
                  src={outUrl}
                  controls
                  autoPlay
                  playsInline
                  className="cc-modal-video"
                />
              </div>
            ) : (
              <div className="cc-modal-preview">
                <div className="cc-modal-thumb">
                  {activeMedia?.thumbnail ? (
                    <img src={activeMedia.thumbnail} alt={projectName} />
                  ) : activeMedia?.previewUrl ? (
                    <video
                      src={activeMedia.previewUrl}
                      muted
                      playsInline
                      preload="metadata"
                    />
                  ) : (
                    <span>{ratio}</span>
                  )}
                  <span className="cc-modal-ratio-tag">{ratio}</span>
                </div>
                <div className="cc-modal-summary">
                  <strong title={projectName}>{projectName || activeMedia?.title || 'Klip'}</strong>
                  <div className="cc-modal-chips">
                    <span>{formatTime(startSec).slice(3)} – {formatTime(endSec).slice(3)} ({Math.max(1, Math.round(endSec - startSec))}s)</span>
                    <span>{getCropModeLabel(cropMode)}</span>
                    <span>{quality === 'balanced' ? '1080p HD' : '720p Cepat'}</span>
                    <span>{subConfig.enabled ? 'Subtitle ON' : 'Tanpa Subtitle'}</span>
                  </div>
                </div>
              </div>
            )}

            <p className="cc-modal-stage">
              {exportJob.error || exportJob.stage || 'Memproses...'}
            </p>

            <div className="cc-dl-track" style={{ height: 6 }}>
              <div
                className="cc-dl-fill"
                style={{ width: `${Math.min(100, Number(exportJob.progress) || 0)}%` }}
              />
            </div>

            <div className="cc-modal-pct">{Math.min(100, Number(exportJob.progress) || 0)}%</div>

            <div className="cc-modal-actions">
              {exporting ? (
                <button type="button" className="cc-out-btn danger" onClick={handleCancelExport}>
                  Batalkan
                </button>
              ) : exportJob.status === 'done' && outUrl ? (
                <>
                  <a
                    href={outUrl}
                    download={outName}
                    className="cc-out-btn primary"
                  >
                    Unduh MP4
                  </a>
                  {isTermux && outName && (
                    <button
                      type="button"
                      className="cc-out-btn"
                      onClick={() => handleSaveGallery(outName)}
                    >
                      Simpan Galeri
                    </button>
                  )}
                  <button
                    type="button"
                    className="cc-out-btn"
                    onClick={() => {
                      setExportJob(null);
                      setActiveNav('outputs');
                    }}
                  >
                    Lihat di Hasil
                  </button>
                </>
              ) : (
                <button type="button" className="cc-out-btn" onClick={() => setExportJob(null)}>
                  Tutup
                </button>
              )}
            </div>
          </div>
        </div>
        );
      })()}
    </div>
  );
}
