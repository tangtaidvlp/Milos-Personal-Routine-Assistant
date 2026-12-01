package com.tom.payment.routinemanager.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The user's one Buddy chat thread (F022). Prod schema: {@code db/F004-chat-history.sql}
 * then {@code db/F022-unified-buddy-chat.sql}.
 */
@Entity
@Table(name = "chat_conversation",
        uniqueConstraints = @UniqueConstraint(name = "ux_chat_conversation_user", columnNames = "user_id"))
@Getter
@Setter
@NoArgsConstructor
public class ChatConversation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Highest message seq assigned in this conversation. */
    @Column(name = "last_message_seq", nullable = false)
    private long lastMessageSeq = 0;

    /** Buddy-only compacted context. Never returned by the API. */
    @Column(name = "summary_text", columnDefinition = "TEXT")
    private String summaryText;

    /** Messages with seq <= this are covered by {@link #summaryText}. */
    @Column(name = "summarized_through_seq", nullable = false)
    private long summarizedThroughSeq = 0;

    @Column(name = "summary_updated_at")
    private Instant summaryUpdatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public static ChatConversation of(User user) {
        ChatConversation c = new ChatConversation();
        c.user = user;
        return c;
    }
}
