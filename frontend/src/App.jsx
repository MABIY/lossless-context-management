import { useState } from 'react';
import SessionList from './components/SessionList';
import ChatPanel from './components/ChatPanel';
import ContextPanel from './components/ContextPanel';
import DemoViewer from './components/DemoViewer';

export default function App() {
  const [tab, setTab] = useState('chat');
  const [currentSessionId, setCurrentSessionId] = useState(null);
  const [contextKey, setContextKey] = useState(0);

  const handleMessageSent = () => {
    setContextKey((k) => k + 1);
  };

  return (
    <div className="app">
      {tab === 'chat' && (
        <SessionList
          currentSessionId={currentSessionId}
          onSelect={setCurrentSessionId}
        />
      )}
      <div className="main-area">
        <div className="app-tabs">
          <button
            className={`app-tab ${tab === 'chat' ? 'active' : ''}`}
            onClick={() => setTab('chat')}
          >
            Chat
          </button>
          <button
            className={`app-tab ${tab === 'demo' ? 'active' : ''}`}
            onClick={() => setTab('demo')}
          >
            Compression Demo
          </button>
        </div>

        {tab === 'chat' && (
          <>
            <ChatPanel
              key={currentSessionId}
              sessionId={currentSessionId}
              onMessageSent={handleMessageSent}
            />
            <ContextPanel
              key={`${currentSessionId}-${contextKey}`}
              sessionId={currentSessionId}
            />
          </>
        )}

        {tab === 'demo' && <DemoViewer />}
      </div>
    </div>
  );
}
