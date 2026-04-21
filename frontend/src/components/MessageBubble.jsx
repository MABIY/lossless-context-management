export default function MessageBubble({ message }) {
  const isUser = message.role === 'user';
  return (
    <div className={`message-bubble ${isUser ? 'user' : 'assistant'}`}>
      <div className="message-role">{message.role}</div>
      <div className="message-content">{message.content}</div>
    </div>
  );
}
