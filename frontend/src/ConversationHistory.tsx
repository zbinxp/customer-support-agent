import { useState } from 'react';
import type { ConversationSummary } from './types';
import styles from './styles.module.css';

type ConversationHistoryProps = {
  conversations: ConversationSummary[];
  activeId: string | null;
  loading: boolean;
  onSelect: (id: string) => void;
  onDelete: (id: string) => void;
};

export default function ConversationHistory({
  conversations,
  activeId,
  loading,
  onSelect,
  onDelete
}: ConversationHistoryProps) {
  const [confirmingId, setConfirmingId] = useState<string | null>(null);

  const handleDelete = (id: string) => {
    if (confirmingId === id) {
      onDelete(id);
      setConfirmingId(null);
    } else {
      setConfirmingId(id);
    }
  };

  return (
    <div className={styles.conversationSidebar}>
      <div className={styles.sidebarHeader}>
        <span>历史会话</span>
        <span className={styles.sidebarBadge}>{conversations.length}</span>
      </div>
      <div className={styles.conversationList}>
        {loading ? (
          <div className={styles.emptyState}>Loading...</div>
        ) : conversations.length === 0 ? (
          <div className={styles.emptyState}>暂无历史会话</div>
        ) : (
          conversations.map((conv) => (
            <div
              key={conv.id}
              className={`${styles.conversationItem} ${activeId === conv.id ? styles.active : ''}`}
              onClick={() => onSelect(conv.id)}
              role="button"
              tabIndex={0}
            >
              <div className={styles.conversationItemTitle}>{conv.title}</div>
              <div className={styles.conversationItemMeta}>
                <span>{formatTime(conv.updatedAt)}</span>
                {confirmingId === conv.id ? (
                  <button
                    className={`${styles.compactButton} ${styles.deleteConfirm}`}
                    onClick={(e) => { e.stopPropagation(); handleDelete(conv.id); }}
                  >
                    确认?
                  </button>
                ) : (
                  <button
                    className={styles.conversationDeleteBtn}
                    onClick={(e) => { e.stopPropagation(); setConfirmingId(conv.id); }}
                    title="删除会话"
                  >
                    ×
                  </button>
                )}
              </div>
              {conv.lastPreview && (
                <div className={styles.conversationItemPreview}>{conv.lastPreview}</div>
              )}
            </div>
          ))
        )}
      </div>
    </div>
  );
}

function formatTime(value: string) {
  if (!value) return '';
  return new Intl.DateTimeFormat(undefined, {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit'
  }).format(new Date(value));
}
