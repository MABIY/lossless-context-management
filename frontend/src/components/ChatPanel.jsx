import { useState, useRef, useEffect } from 'react';
import { chat } from '../api/client';
import MessageBubble from './MessageBubble';

export default function ChatPanel({ sessionId, onMessageSent }) {
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState('');
  const [sending, setSending] = useState(false);
  const bottomRef = useRef(null);

  useEffect(() => {
    if (sessionId) {
      setMessages([]);
    }
  }, [sessionId]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages]);

  const handleSend = async () => {
    const text = input.trim();
    if (!text || !sessionId || sending) return;
    setSending(true);
    setMessages((prev) => [...prev, { role: 'user', content: text }]);
    setInput('');
    try {
      const res = await chat(sessionId, text);
      setMessages((prev) => [...prev, { role: 'assistant', content: res.reply }]);
      onMessageSent?.();
    } catch (e) {
      setMessages((prev) => [...prev, { role: 'assistant', content: `[Error] ${e.message}` }]);
    } finally {
      setSending(false);
    }
  };

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSend();
    }
  };

  if (!sessionId) {
    return <div className="chat-panel empty">Select or create a session to start chatting</div>;
  }

  return (
    <div className="chat-panel">
      <div className="messages">
        {messages.map((m, i) => (
          <MessageBubble key={i} message={m} />
        ))}
        {sending && <div className="loading-indicator">Thinking...</div>}
        <div ref={bottomRef} />
      </div>
      <div className="input-bar">
        <textarea
          value={input}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={handleKeyDown}
          placeholder="Type a message..."
          rows={1}
          disabled={sending}
        />
        <button className="btn btn-primary" onClick={handleSend} disabled={sending || !input.trim()}>
          Send
        </button>
      </div>
    </div>
  );
}
