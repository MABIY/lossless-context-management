import { useState, useEffect } from 'react';
import { getDemoStrategies, getDemoContext } from '../api/client';
import CompressionEvent from './CompressionEvent';

const STRATEGY_LABELS = {
  TOOL_INVOCATION_COMPRESS: '1. Tool Invocation Compress',
  LARGE_MESSAGE_OFFLOAD_WITH_PROTECTION: '2. Large Message Offload (Protected)',
  LARGE_MESSAGE_OFFLOAD: '3. Large Message Offload (No Protection)',
  PREVIOUS_ROUND_CONVERSATION_SUMMARY: '4. Previous Round Summary',
  CURRENT_ROUND_LARGE_MESSAGE_SUMMARY: '5. Current Round Large Summary',
  CURRENT_ROUND_MESSAGE_COMPRESS: '6. Current Round Compress',
};

function MemoryList({ title, messages }) {
  if (!messages || messages.length === 0) {
    return <div className="memory-list"><h4>{title}</h4><p className="empty-text">No messages</p></div>;
  }
  return (
    <div className="memory-list">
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

export default function DemoViewer() {
  const [strategies, setStrategies] = useState([]);
  const [selected, setSelected] = useState(null);
  const [data, setData] = useState(null);
  const [config, setConfig] = useState(null);
  const [loading, setLoading] = useState(false);
  const [expandedOffloads, setExpandedOffloads] = useState({});

  useEffect(() => {
    getDemoStrategies().then(setStrategies).catch(console.error);
  }, []);

  const handleSelect = async (name) => {
    if (!name) return;
    setSelected(name);
    setLoading(true);
    setData(null);
    setConfig(null);
    try {
      const res = await getDemoContext(name);
      setData(res);
      // Also fetch the config
      const configRes = await fetch(`/api/demo/${name}/config`);
      if (configRes.ok) {
        setConfig(await configRes.json());
      }
    } catch (e) {
      console.error('Failed to load demo context', e);
    } finally {
      setLoading(false);
    }
  };

  const toggleOffload = (key) => {
    setExpandedOffloads((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  return (
    <div className="demo-viewer">
      <div className="demo-sidebar">
        <h3>Compression Strategies</h3>
        <ul className="demo-strategy-list">
          {strategies.map((s) => (
            <li
              key={s.name}
              className={`demo-strategy-item ${s.name === selected ? 'active' : ''} ${!s.hasData ? 'disabled' : ''}`}
              onClick={() => s.hasData && handleSelect(s.name)}
            >
              <span className="strategy-label">{STRATEGY_LABELS[s.name] || s.name}</span>
              {!s.hasData && <span className="strategy-status">No data</span>}
            </li>
          ))}
        </ul>
      </div>

      <div className="demo-content">
        {!selected ? (
          <div className="demo-empty">
            <p>Select a compression strategy to view its context and compression events.</p>
            <p className="hint">Run the backend integration tests first to generate test data.</p>
          </div>
        ) : loading ? (
          <div className="demo-empty">Loading...</div>
        ) : !data ? (
          <div className="demo-empty">No data available for this strategy.</div>
        ) : (
          <>
            {config && (
              <div className="demo-config">
                <h4>Test Config</h4>
                <div className="config-grid">
                  <span>msgThreshold</span><span>{config.msgThreshold}</span>
                  <span>lastKeep</span><span>{config.lastKeep}</span>
                  <span>tokenRatio</span><span>{config.tokenRatio}</span>
                  <span>maxToken</span><span>{config.maxToken}</span>
                  <span>largePayloadThreshold</span><span>{config.largePayloadThreshold}</span>
                  <span>minConsecutiveToolMsgs</span><span>{config.minConsecutiveToolMessages}</span>
                </div>
              </div>
            )}

            {data.compressionEvents && data.compressionEvents.length > 0 && (
              <div className="compression-events">
                <h4>Compression Events</h4>
                {data.compressionEvents.map((ev, i) => (
                  <CompressionEvent key={i} event={ev} />
                ))}
              </div>
            )}

            <div className="memory-compare">
              <MemoryList title="Working Memory (LLM sees)" messages={data.workingMemory} />
              <MemoryList title="Original Memory (Full history)" messages={data.originalMemory} />
            </div>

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
          </>
        )}
      </div>
    </div>
  );
}
