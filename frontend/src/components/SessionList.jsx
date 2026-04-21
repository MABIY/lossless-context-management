import { createSession, getSessions, deleteSession } from '../api/client';
import { useState } from 'react';

export default function SessionList({ currentSessionId, onSelect }) {
  const [sessions, setSessions] = useState([]);
  const [loading, setLoading] = useState(false);

  const loadSessions = async () => {
    setLoading(true);
    try {
      const data = await getSessions();
      setSessions(data);
    } finally {
      setLoading(false);
    }
  };

  const handleCreate = async () => {
    try {
      const res = await createSession();
      await loadSessions();
      onSelect(res.sessionId);
    } catch (e) {
      console.error('Failed to create session', e);
    }
  };

  const handleDelete = async (e, sessionId) => {
    e.stopPropagation();
    try {
      await deleteSession(sessionId);
      if (sessionId === currentSessionId) onSelect(null);
      await loadSessions();
    } catch (e) {
      console.error('Failed to delete session', e);
    }
  };

  return (
    <aside className="session-list">
      <div className="session-list-header">
        <h3>Sessions</h3>
        <button className="btn btn-primary btn-sm" onClick={handleCreate}>
          + New
        </button>
      </div>
      <button className="btn btn-block" onClick={loadSessions} disabled={loading}>
        {loading ? 'Loading...' : 'Refresh'}
      </button>
      <ul className="session-items">
        {sessions.map((s) => (
          <li
            key={s.sessionId}
            className={`session-item ${s.sessionId === currentSessionId ? 'active' : ''}`}
            onClick={() => onSelect(s.sessionId)}
          >
            <span className="session-id" title={s.sessionId}>
              {s.sessionId.slice(0, 8)}...
            </span>
            <span className="session-count">{s.messageCount} msgs</span>
            <button
              className="btn-delete"
              title="Delete session"
              onClick={(e) => handleDelete(e, s.sessionId)}
            >
              &times;
            </button>
          </li>
        ))}
      </ul>
    </aside>
  );
}
