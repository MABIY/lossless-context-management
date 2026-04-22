import { useState, useEffect, useRef, useCallback } from 'react';
import { getContext, triggerCompress } from '../api/client';
import CompressionEvent from './CompressionEvent';

function MemoryList({ title, variant, messages }) {
  if (!messages || messages.length === 0) {
    return <div className={`memory-list ${variant}`}><h4>{title}</h4><p className="empty-text">No messages</p></div>;
  }
  return (
    <div className={`memory-list ${variant}`}>
      <h4>{title}</h4>
      {messages.map((m, i) => (
        <div key={i} className={`memory-item ${m.role}`}>
          <span className="memory-role">{m.role}</span>
          <span className="memory-content">{m.content}</span>
        </div>
      ))}
    </div>
  );
}

export default function ContextPanel({ sessionId }) {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [compressing, setCompressing] = useState(false);
  const [expandedOffloads, setExpandedOffloads] = useState({});
  const [panelHeight, setPanelHeight] = useState(400);
  const panelRef = useRef(null);
  const dragging = useRef(false);
  const startY = useRef(0);
  const startH = useRef(0);

  const loadContext = async () => {
    if (!sessionId) return;
    setLoading(true);
    try {
      const res = await getContext(sessionId);
      setData(res);
    } catch (e) {
      console.error('Failed to load context', e);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadContext();
  }, [sessionId]);

  const handleCompress = async () => {
    if (!sessionId || compressing) return;
    setCompressing(true);
    try {
      await triggerCompress(sessionId);
      await loadContext();
    } catch (e) {
      console.error('Compression failed', e);
    } finally {
      setCompressing(false);
    }
  };

  const toggleOffload = (key) => {
    setExpandedOffloads((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  const onDragStart = useCallback((e) => {
    e.preventDefault();
    dragging.current = true;
    startY.current = e.clientY;
    startH.current = panelHeight;
    document.addEventListener('mousemove', onDragMove);
    document.addEventListener('mouseup', onDragEnd);
    document.body.style.cursor = 'ns-resize';
    document.body.style.userSelect = 'none';
  }, [panelHeight]);

  const onDragMove = useCallback((e) => {
    if (!dragging.current) return;
    const delta = startY.current - e.clientY;
    const newH = Math.max(150, Math.min(window.innerHeight - 200, startH.current + delta));
    setPanelHeight(newH);
  }, []);

  const onDragEnd = useCallback(() => {
    dragging.current = false;
    document.removeEventListener('mousemove', onDragMove);
    document.removeEventListener('mouseup', onDragEnd);
    document.body.style.cursor = '';
    document.body.style.userSelect = '';
  }, []);

  if (!sessionId) {
    return <div className="context-panel empty">Select a session to view context</div>;
  }

  return (
    <div className="context-panel" ref={panelRef} style={{ height: panelHeight }}>
      <div className="resize-handle" onMouseDown={onDragStart} />
      <div className="context-header">
        <h3>Context View</h3>
        <button className="btn btn-sm" onClick={loadContext} disabled={loading}>
          {loading ? 'Loading...' : 'Refresh'}
        </button>
        <button className="btn btn-primary btn-sm" onClick={handleCompress} disabled={compressing}>
          {compressing ? 'Compressing...' : 'Compress'}
        </button>
      </div>

      {!data ? (
        <p className="empty-text">Loading context...</p>
      ) : (
        <div className="context-body">
          <div className="memory-compare">
            <MemoryList variant="working" title="Working Memory (LLM sees)" messages={data.workingMemory} />
            <MemoryList variant="original" title="Original Memory (Full history)" messages={data.originalMemory} />
          </div>

          {data.compressionEvents && data.compressionEvents.length > 0 && (
            <div className="compression-events">
              <h4>Compression Events</h4>
              {data.compressionEvents.map((ev, i) => (
                <CompressionEvent key={i} event={ev} />
              ))}
            </div>
          )}

          {data.offloadContext && Object.keys(data.offloadContext).length > 0 && (
            <div className="offload-section">
              <h4>Offloaded Context</h4>
              {Object.entries(data.offloadContext).map(([uuid, msgs]) => (
                <div key={uuid} className="offload-group">
                  <button className="offload-toggle" onClick={() => toggleOffload(uuid)}>
                    {expandedOffloads[uuid] ? '▼' : '▶'} {uuid.slice(0, 8)}...
                    <span className="offload-count">({msgs.length} messages)</span>
                  </button>
                  {expandedOffloads[uuid] && (
                    <div className="offload-messages">
                      {msgs.map((m, i) => (
                        <div key={i} className={`memory-item ${m.role}`}>
                          <span className="memory-role">{m.role}</span>
                          <span className="memory-content">{m.content}</span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
