export default function CompressionEvent({ event }) {
  return (
    <div className="compression-event">
      <div className="event-header">
        <span className="event-strategy">{event.strategy}</span>
        <span className="event-time">{event.timestamp}</span>
      </div>
      <div className="event-details">
        <span>Messages: {event.messagesBefore} → {event.messagesAfter}</span>
        <span className="event-tokens">Tokens saved: {event.tokensSaved}</span>
      </div>
    </div>
  );
}
