import React, { useEffect, useRef, useState } from 'react';

function formatClock(sec) {
  const s = Math.max(0, Math.floor(Number(sec) || 0));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = s % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
  }
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
}

function parseClock(text) {
  const cleaned = String(text || '').trim().replace(/\./g, ':').replace(/,/g, ':');
  if (!cleaned) return null;
  if (/^\d+$/.test(cleaned)) {
    return Number(cleaned);
  }
  const parts = cleaned.split(':').map((p) => Number(p));
  if (parts.some((n) => !Number.isFinite(n) || n < 0)) return null;
  if (parts.length === 2) {
    return parts[0] * 60 + parts[1];
  }
  if (parts.length === 3) {
    return parts[0] * 3600 + parts[1] * 60 + parts[2];
  }
  return null;
}

export default function TrimTimeline({
  activeMedia,
  startSec,
  endSec,
  currentTime,
  onChangeRange,
  onSeek,
}) {
  const trackRef = useRef(null);
  const dragRef = useRef(null);
  const [frames, setFrames] = useState([]);
  const [startDraft, setStartDraft] = useState('');
  const [endDraft, setEndDraft] = useState('');
  const [editingField, setEditingField] = useState(null);

  const duration = Math.max(1, Number(activeMedia?.duration) || 30);
  const safeStart = Math.max(0, Math.min(startSec, duration - 1));
  const safeEnd = Math.max(safeStart + 1, Math.min(endSec, duration));
  const clipDur = Math.max(1, Math.round(safeEnd - safeStart));

  useEffect(() => {
    if (editingField !== 'start') setStartDraft(formatClock(safeStart));
  }, [safeStart, editingField]);

  useEffect(() => {
    if (editingField !== 'end') setEndDraft(formatClock(safeEnd));
  }, [safeEnd, editingField]);

  const commitStart = () => {
    setEditingField(null);
    const parsed = parseClock(startDraft);
    if (parsed === null) {
      setStartDraft(formatClock(safeStart));
      return;
    }
    const nextStart = Math.max(0, Math.min(duration - 1, Math.round(parsed)));
    let nextEnd = safeEnd;
    if (nextStart >= nextEnd) {
      nextEnd = Math.min(duration, Math.max(nextStart + 1, nextStart + clipDur));
    }
    onChangeRange(nextStart, nextEnd);
    onSeek?.(nextStart);
    setStartDraft(formatClock(nextStart));
    setEndDraft(formatClock(nextEnd));
  };

  const commitEnd = () => {
    setEditingField(null);
    const parsed = parseClock(endDraft);
    if (parsed === null) {
      setEndDraft(formatClock(safeEnd));
      return;
    }
    const nextEnd = Math.max(1, Math.min(duration, Math.round(parsed)));
    let nextStart = safeStart;
    if (nextEnd <= nextStart) {
      nextStart = Math.max(0, nextEnd - Math.min(clipDur, nextEnd));
    }
    onChangeRange(nextStart, nextEnd);
    if (currentTime < nextStart || currentTime > nextEnd) {
      onSeek?.(nextStart);
    }
    setStartDraft(formatClock(nextStart));
    setEndDraft(formatClock(nextEnd));
  };

  // Extract 8 real filmstrip frames from any downloaded/local video previewUrl
  useEffect(() => {
    if (!activeMedia?.previewUrl) {
      setFrames([]);
      return;
    }

    let cancelled = false;
    const vid = document.createElement('video');
    vid.src = activeMedia.previewUrl;
    vid.muted = true;
    vid.preload = 'auto';
    vid.playsInline = true;

    const extract = async () => {
      await new Promise((resolve) => {
        vid.onloadedmetadata = resolve;
        vid.onerror = resolve;
      });
      const total = vid.duration || duration;
      if (!total || cancelled) return;

      const count = 8;
      const canvas = document.createElement('canvas');
      canvas.width = 160;
      canvas.height = 96;
      const ctx = canvas.getContext('2d');
      const captured = [];

      for (let i = 0; i < count; i++) {
        if (cancelled) return;
        const target = Math.min(total - 0.1, ((i + 0.5) / count) * total);
        await new Promise((resolve) => {
          const onSeeked = () => {
            vid.removeEventListener('seeked', onSeeked);
            resolve();
          };
          vid.addEventListener('seeked', onSeeked);
          vid.currentTime = Math.max(0, target);
        });
        if (cancelled) return;
        ctx.drawImage(vid, 0, 0, canvas.width, canvas.height);
        captured.push(canvas.toDataURL('image/jpeg', 0.65));
      }
      if (!cancelled) setFrames(captured);
    };

    extract().catch(() => {});
    return () => {
      cancelled = true;
      vid.src = '';
    };
  }, [activeMedia?.id]);

  const clientXToSec = (clientX) => {
    const el = trackRef.current;
    if (!el) return 0;
    const rect = el.getBoundingClientRect();
    const ratio = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
    return ratio * duration;
  };

  const startDrag = (mode, e) => {
    e.stopPropagation();
    if (!activeMedia) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    dragRef.current = {
      mode,
      originSec: clientXToSec(e.clientX),
      initStart: safeStart,
      initEnd: safeEnd,
    };
  };

  const handlePointerMove = (e) => {
    if (!dragRef.current) return;
    const { mode, originSec, initStart, initEnd } = dragRef.current;
    const curSec = clientXToSec(e.clientX);
    const minLen = Math.min(3, duration);

    if (mode === 'left') {
      const nextStart = Math.max(0, Math.min(initEnd - minLen, Math.round(curSec)));
      onChangeRange(nextStart, initEnd);
      onSeek?.(nextStart);
    } else if (mode === 'right') {
      const nextEnd = Math.min(duration, Math.max(initStart + minLen, Math.round(curSec)));
      onChangeRange(initStart, nextEnd);
      onSeek?.(nextEnd);
    } else if (mode === 'move') {
      const delta = curSec - originSec;
      const len = initEnd - initStart;
      let nextStart = Math.round(initStart + delta);
      nextStart = Math.max(0, Math.min(duration - len, nextStart));
      onChangeRange(nextStart, Math.min(duration, nextStart + len));
      onSeek?.(nextStart);
    }
  };

  const stopDrag = () => {
    dragRef.current = null;
  };

  const handleTrackClick = (e) => {
    if (!activeMedia || dragRef.current) return;
    const sec = clientXToSec(e.clientX);
    onSeek?.(sec);
  };

  const leftPct = (safeStart / duration) * 100;
  const widthPct = ((safeEnd - safeStart) / duration) * 100;
  const playheadPct = Math.max(0, Math.min(100, (currentTime / duration) * 100));

  // Build 7 evenly spaced ruler timestamps
  const rulerTicks = Array.from({ length: 7 }, (_, i) =>
    formatClock((duration * i) / 6)
  );

  return (
    <section className="cc-timeline">
      <div className="cc-timeline-bar">
        <div className="cc-tl-tools">
          <span className="cc-tl-label">Timeline</span>
          {activeMedia && (
            <div className="cc-tl-range-badge" title="Ketik menit:detik (mis. 12:50) lalu Enter">
              <input
                type="text"
                inputMode="text"
                aria-label="Waktu mulai"
                className="cc-tl-time-input"
                value={startDraft}
                onFocus={(e) => {
                  setEditingField('start');
                  e.target.select();
                }}
                onChange={(e) => setStartDraft(e.target.value)}
                onBlur={commitStart}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') {
                    e.currentTarget.blur();
                  } else if (e.key === 'Escape') {
                    setEditingField(null);
                    setStartDraft(formatClock(safeStart));
                    e.currentTarget.blur();
                  }
                }}
              />
              <span className="cc-tl-sep">–</span>
              <input
                type="text"
                inputMode="text"
                aria-label="Waktu selesai"
                className="cc-tl-time-input"
                value={endDraft}
                onFocus={(e) => {
                  setEditingField('end');
                  e.target.select();
                }}
                onChange={(e) => setEndDraft(e.target.value)}
                onBlur={commitEnd}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') {
                    e.currentTarget.blur();
                  } else if (e.key === 'Escape') {
                    setEditingField(null);
                    setEndDraft(formatClock(safeEnd));
                    e.currentTarget.blur();
                  }
                }}
              />
              <strong className="cc-tl-dur">{clipDur} dtk</strong>
            </div>
          )}
        </div>

        {activeMedia && (
          <div className="cc-tl-presets">
            {[15, 30, 45, 60].map((d) => (
              <button
                key={d}
                type="button"
                className={`cc-tl-pill ${clipDur === d ? 'active' : ''}`}
                onClick={() => {
                  const nextEnd = Math.min(duration, safeStart + d);
                  onChangeRange(safeStart, Math.max(safeStart + 1, nextEnd));
                }}
              >
                {d}s
              </button>
            ))}
          </div>
        )}
      </div>

      <div className="cc-timeline-ruler">
        {rulerTicks.map((t, i) => (
          <span key={i}>{t}</span>
        ))}
      </div>

      <div className="cc-timeline-tracks">
        {!activeMedia ? (
          <div className="cc-track-empty">
            Impor video dari YouTube atau tombol + untuk mulai menggeser potongan klip
          </div>
        ) : (
          <div
            ref={trackRef}
            className="cc-trim-strip"
            onClick={handleTrackClick}
            onPointerMove={handlePointerMove}
            onPointerUp={stopDrag}
            onPointerCancel={stopDrag}
          >
            {/* Filmstrip frames */}
            <div className="cc-filmstrip-frames">
              {frames.length > 0
                ? frames.map((src, i) => (
                    <img key={i} src={src} alt="" draggable={false} />
                  ))
                : Array.from({ length: 8 }).map((_, i) => (
                    <div key={i} className="cc-filmstrip-skeleton" />
                  ))}
            </div>

            {/* Dimmed masks outside selected range */}
            <div className="cc-trim-dim left" style={{ width: `${leftPct}%` }} />
            <div
              className="cc-trim-dim right"
              style={{ left: `${leftPct + widthPct}%`, width: `${Math.max(0, 100 - leftPct - widthPct)}%` }}
            />

            {/* White selection window + circular left/right handles */}
            <div
              className="cc-trim-window"
              style={{ left: `${leftPct}%`, width: `${widthPct}%` }}
              onPointerDown={(e) => startDrag('move', e)}
            >
              <div
                className="cc-trim-handle left"
                title="Geser detik mulai"
                onPointerDown={(e) => startDrag('left', e)}
              />
              <div
                className="cc-trim-handle right"
                title="Geser detik selesai"
                onPointerDown={(e) => startDrag('right', e)}
              />
            </div>

            {/* Cyan playhead */}
            <div className="cc-strip-playhead" style={{ left: `${playheadPct}%` }} />
          </div>
        )}
      </div>
    </section>
  );
}
