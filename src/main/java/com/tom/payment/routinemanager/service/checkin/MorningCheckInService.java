package com.tom.payment.routinemanager.service.checkin;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.tom.payment.routinemanager.dto.ChatMessageDto;
import com.tom.payment.routinemanager.dto.CheckInResponse;
import com.tom.payment.routinemanager.funcs.CheckInBrief;
import com.tom.payment.routinemanager.funcs.CheckInFacts;
import com.tom.payment.routinemanager.funcs.CheckInTemplate;
import com.tom.payment.routinemanager.funcs.CheckInTextCheck;
import com.tom.payment.routinemanager.model.ChatConversation;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.service.BuddyAiService;
import com.tom.payment.routinemanager.service.BuddyCall;
import com.tom.payment.routinemanager.service.BuddyContextService;
import com.tom.payment.routinemanager.service.BuddyPage;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.service.UserSettingsService;
import com.tom.payment.routinemanager.service.UserTimeService;
import com.tom.payment.routinemanager.service.chat.ChatContext;
import com.tom.payment.routinemanager.service.chat.ChatConversationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * The morning check-in (F023, contracts/check-in-api.md "Server flow"): at most one per user and local
 * day. The AI call runs outside any transaction; only the claimer calls it. A failure posts nothing and
 * is retried on the next visit.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MorningCheckInService {

    private final UserTimeService userTimeService;
    private final UserSettingsService settingsService;
    private final BuddyCheckInStore store;
    private final CheckInFactsReader factsReader;
    private final BuddyContextService buddyContext;
    private final BuddyAiService buddyAi;
    private final ChatConversationService conversations;
    private final TransactionTemplate transactionTemplate;

    /** @param localTime the user's local time, or null when the client didn't send a valid one */
    public CheckInResponse run(User user, LocalTime localTime) {
        LocalDate today = userTimeService.today(user);
        LocalDate lastVisit = store.lastVisit(user.getId(), today).orElse(null);
        if (!settingsService.morningCheckIn(user.getId())) {
            store.skip(user.getId(), today);
            return CheckInResponse.notPosted();
        }
        if (!store.claim(user.getId(), today)) {
            return CheckInResponse.notPosted();
        }
        try {
            CheckInFacts facts = factsReader.read(user, today, lastVisit);
            BuddyPrompt prompt = buddyContext.build(user, BuddyCall.CHECK_IN, new BuddyPage.Today(today), localTime, ChatContext.empty());
            String text = buddyAi.checkIn(prompt, CheckInBrief.text(facts));
            if (!CheckInTextCheck.accepts(text, facts)) {
                log.debug("Check-in text of user {} refused, using the template", user.getId());
                text = CheckInTemplate.text(facts);
            }
            return CheckInResponse.posted(post(user, today, text.trim()));
        } catch (RuntimeException e) {
            // Never log the exception itself: a provider error can echo the prompt.
            log.warn("Morning check-in failed for user {}: {}", user.getId(), e.getClass().getSimpleName());
            store.markFailed(user.getId(), today);
            return CheckInResponse.notPosted();
        }
    }

    private ChatMessageDto post(User user, LocalDate today, String text) {
        ChatConversation conversation = conversations.getOrCreate(user);
        return transactionTemplate.execute(status -> {
            ChatMessageDto message = conversations.appendAssistant(conversation.getId(), text);
            store.markPosted(user.getId(), today);
            return message;
        });
    }
}
