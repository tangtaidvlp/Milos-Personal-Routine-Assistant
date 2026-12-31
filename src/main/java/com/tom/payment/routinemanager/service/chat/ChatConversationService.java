package com.tom.payment.routinemanager.service.chat;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.tom.payment.routinemanager.config.AiTrace;
import com.tom.payment.routinemanager.config.ChatHistoryProperties;
import com.tom.payment.routinemanager.dto.ChatHistoryPage;
import com.tom.payment.routinemanager.dto.ChatMessageDto;
import com.tom.payment.routinemanager.funcs.BuddyPageLabel;
import com.tom.payment.routinemanager.funcs.ChatReplayRules;
import com.tom.payment.routinemanager.model.ChatConversation;
import com.tom.payment.routinemanager.model.ChatMessage;
import com.tom.payment.routinemanager.model.ChatRole;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.ChatConversationRepository;
import com.tom.payment.routinemanager.repository.ChatMessageRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Stores the user's one Buddy conversation (F022) and builds Buddy's context from it. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatConversationService {

    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatHistoryProperties properties;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;
    private final EntityManager entityManager;
    private final Clock clock;

    // ---------- lookup ----------

    @Transactional(readOnly = true)
    public Optional<ChatConversation> find(UUID userId) {
        return conversationRepository.findByUser_Id(userId);
    }

    public ChatConversation getOrCreate(User user) {
        Optional<ChatConversation> existing = find(user.getId());
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return transactionTemplate.execute(status -> conversationRepository.saveAndFlush(ChatConversation.of(user)));
        } catch (DataIntegrityViolationException race) {
            // Another request created it first (unique index on the user).
            return find(user.getId()).orElseThrow(() -> race);
        }
    }

    // ---------- Buddy context ----------

    /** Summary + every message after it, oldest first. A user message is prefixed with the page it was sent from. */
    @Transactional(readOnly = true)
    public ChatContext buildContext(ChatConversation c) {
        List<Message> recent = new ArrayList<>();
        for (ChatMessage m : messageRepository.findByConversation_IdAndSeqGreaterThanOrderBySeqAsc(
                c.getId(), c.getSummarizedThroughSeq())) {
            recent.add(m.getRole() == ChatRole.USER
                    ? new UserMessage(BuddyPageLabel.tag(m.getPage(), m.getContent()))
                    : new AssistantMessage(m.getContent()));
        }
        ChatContext context = new ChatContext(c.getSummaryText(), ChatReplayRules.join(recent));
        String summary = c.getSummaryText();
        AiTrace.log("CONTEXT", "history", "summary: " + (summary == null || summary.isBlank() ? "none"
                : summary.length() + " chars, covers seq ≤ " + c.getSummarizedThroughSeq())
                + "\nmessages after cursor: " + context.recentMessages().size());
        return context;
    }

    // ---------- writes ----------

    /**
     * Stores one user message (with the label of the page it was sent from) and Buddy's reply.
     * Called only after the reply is ready, so a failed call that changed nothing stores nothing.
     */
    @Transactional
    public void appendExchange(UUID conversationId, String userText, String pageLabel, String assistantText) {
        ChatConversation c = conversationRepository.findByIdForUpdate(conversationId).orElseThrow();
        // With open-in-view the conversation is usually already in this request's persistence
        // context, and the locking query hands back that cached copy. Re-read it now that we
        // hold the row lock, so concurrent messages never reuse a seq (F008, found by
        // ChatSequenceLockingIntegrationTest).
        entityManager.refresh(c);
        long seq = c.getLastMessageSeq();
        Instant now = Instant.now();
        messageRepository.save(new ChatMessage(c, seq + 1, ChatRole.USER, userText, now, pageLabel));
        messageRepository.save(new ChatMessage(c, seq + 2, ChatRole.ASSISTANT, assistantText, now, null));
        c.setLastMessageSeq(seq + 2);
        events.publishEvent(new ConversationAppendedEvent(conversationId));
    }

    /**
     * Stores one assistant message that answers nothing (the morning check-in, F023). Joins the caller's
     * transaction, so the caller can store its own state with it.
     */
    @Transactional
    public ChatMessageDto appendAssistant(UUID conversationId, String text) {
        ChatConversation c = conversationRepository.findByIdForUpdate(conversationId).orElseThrow();
        entityManager.refresh(c); // see appendExchange
        long seq = c.getLastMessageSeq() + 1;
        ChatMessage message = messageRepository.save(new ChatMessage(c, seq, ChatRole.ASSISTANT, text, clock.instant(), null));
        c.setLastMessageSeq(seq);
        events.publishEvent(new ConversationAppendedEvent(conversationId));
        return ChatMessageDto.from(message);
    }

    // ---------- history ----------

    /**
     * Newest {@code limit} messages (or those before {@code before}),
     * returned oldest first.
     */
    @Transactional(readOnly = true)
    public ChatHistoryPage getHistory(Optional<ChatConversation> conversation, Long before, Integer limit) {
        if (conversation.isEmpty()) {
            return ChatHistoryPage.empty();
        }
        UUID id = conversation.get().getId();
        int size = properties.pageSizeFor(limit);
        PageRequest page = PageRequest.of(0, size);

        List<ChatMessage> desc = before == null
                ? messageRepository.findByConversation_IdOrderBySeqDesc(id, page)
                : messageRepository.findByConversation_IdAndSeqLessThanOrderBySeqDesc(id, before, page);
        if (desc.isEmpty()) {
            return ChatHistoryPage.empty();
        }
        List<ChatMessage> asc = new ArrayList<>(desc);
        Collections.reverse(asc);

        long firstSeq = asc.get(0).getSeq();
        boolean hasMore = messageRepository.existsByConversation_IdAndSeqLessThan(id, firstSeq);
        return new ChatHistoryPage(
                asc.stream().map(ChatMessageDto::from).toList(),
                hasMore,
                hasMore ? firstSeq : null);
    }
}
