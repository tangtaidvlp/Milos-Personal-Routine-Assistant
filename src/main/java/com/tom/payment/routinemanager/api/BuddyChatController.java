package com.tom.payment.routinemanager.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.AiCallProperties;
import com.tom.payment.routinemanager.config.AiTrace;
import com.tom.payment.routinemanager.config.CurrentUserGuard;
import com.tom.payment.routinemanager.config.ReflectionProperties;
import com.tom.payment.routinemanager.dto.BuddyChangeView;
import com.tom.payment.routinemanager.dto.BuddyMessageRequest;
import com.tom.payment.routinemanager.dto.BuddyMessageResponse;
import com.tom.payment.routinemanager.dto.BuddyPageRef;
import com.tom.payment.routinemanager.dto.ChatHistoryPage;
import com.tom.payment.routinemanager.dto.GoalProposalView;
import com.tom.payment.routinemanager.funcs.BuddyFallbackReply;
import com.tom.payment.routinemanager.funcs.BuddyPageLabel;
import com.tom.payment.routinemanager.funcs.BuddyPageRules;
import com.tom.payment.routinemanager.funcs.TimeOfDay;
import com.tom.payment.routinemanager.model.ChatConversation;
import com.tom.payment.routinemanager.model.DefaultRoutine;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.DefaultRoutineRepository;
import com.tom.payment.routinemanager.service.AiRateLimiter;
import com.tom.payment.routinemanager.service.BuddyAiService;
import com.tom.payment.routinemanager.service.BuddyCall;
import com.tom.payment.routinemanager.service.BuddyContextService;
import com.tom.payment.routinemanager.service.BuddyPage;
import com.tom.payment.routinemanager.service.BuddyPrompt;
import com.tom.payment.routinemanager.service.BuddyReply;
import com.tom.payment.routinemanager.service.PersonalGoalService;
import com.tom.payment.routinemanager.service.UserTimeService;
import com.tom.payment.routinemanager.service.aitools.BuddyTurn;
import com.tom.payment.routinemanager.service.chat.ChatContext;
import com.tom.payment.routinemanager.service.chat.ChatConversationService;
import com.tom.payment.routinemanager.service.reflection.ReflectionFeedbackService;
import com.tom.payment.routinemanager.service.reflection.ReflectionService;

import lombok.extern.slf4j.Slf4j;

/**
 * The one Buddy chat (F022): one conversation per user, from any page. Each message says which page
 * is in view; the exchange is stored once Buddy has replied (or, when Buddy changed data and then
 * failed, with a server-written reply listing the changes).
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/users/{userId}/buddy/messages")
public class BuddyChatController {

    private static final int MAX_MESSAGE_CHARS = 2000;

    private final BuddyAiService buddyAi;
    private final ChatConversationService conversations;
    private final CurrentUserGuard userGuard;
    private final DefaultRoutineRepository defaultRoutineRepository;
    private final ReflectionService reflectionService;
    private final PersonalGoalService goalService;
    private final UserTimeService userTimeService;
    private final AiRateLimiter rateLimiter;
    private final BuddyContextService buddyContext;
    private final AiCallProperties aiProperties;
    private final ReflectionProperties reflectionProperties;

    public BuddyChatController(BuddyAiService buddyAi,
                               ChatConversationService conversations,
                               CurrentUserGuard userGuard,
                               DefaultRoutineRepository defaultRoutineRepository,
                               ReflectionService reflectionService,
                               PersonalGoalService goalService,
                               UserTimeService userTimeService,
                               AiRateLimiter rateLimiter,
                               BuddyContextService buddyContext,
                               AiCallProperties aiProperties,
                               ReflectionProperties reflectionProperties) {
        this.buddyAi = buddyAi;
        this.conversations = conversations;
        this.userGuard = userGuard;
        this.defaultRoutineRepository = defaultRoutineRepository;
        this.reflectionService = reflectionService;
        this.goalService = goalService;
        this.userTimeService = userTimeService;
        this.rateLimiter = rateLimiter;
        this.buddyContext = buddyContext;
        this.aiProperties = aiProperties;
        this.reflectionProperties = reflectionProperties;
    }

    @Operation(summary = "Send Buddy message")
    @PostMapping
    public ResponseEntity<BuddyMessageResponse> send(@PathVariable UUID userId, @RequestBody BuddyMessageRequest request) {
        AiTrace.phase("CHECK CHAT REQUEST");
        User user = userGuard.requireUser(userId);
        String message = requireMessage(request.message());
        BuddyPageRef ref = BuddyPageRules.parse(request.page(), userTimeService.today(user), reflectionProperties.enabled());
        ResolvedPage page = resolve(user, ref);
        rateLimiter.acquire(userId); // outside the AI try: a 429 must not become a 503

        AiTrace.log("REQUEST", "user=" + userId + " · page=" + page.label(), message);
        ChatConversation conversation = conversations.getOrCreate(user);
        ChatContext context = conversations.buildContext(conversation);
        BuddyPrompt prompt = buddyContext.build(user, BuddyCall.CHAT, page.page(),
                TimeOfDay.parse(request.localTime()).orElse(null), context);
        BuddyTurn turn = new BuddyTurn(userId, page.page(), page.label(), goalService, aiProperties.maxToolCalls());

        BuddyReply reply = null;
        try {
            reply = buddyAi.chat(prompt, context, message, turn);
        } catch (RuntimeException e) {
            log.warn("Buddy chat failed for user {}", userId, e);
        }
        String text = reply == null ? null : reply.text();
        BuddyMessageResponse response;
        if (text != null && !text.isBlank()) {
            response = response(text, reply.goalProposal(), turn);
        } else if (!turn.changes().isEmpty()) {
            // Buddy changed data and then failed: tell the user and remember it (FR-006).
            response = response(BuddyFallbackReply.text(turn.changes()), null, turn);
        } else {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, ReflectionFeedbackService.AI_UNAVAILABLE);
        }
        conversations.appendExchange(conversation.getId(), message, page.label(), response.reply());
        AiTrace.log("REPLY", "stored · changes=" + response.changes().size() + " · goalProposal=" + (response.goalProposal() != null ? "yes" : "no"), response.reply());
        return ResponseEntity.ok(response);
    }

    @Operation(summary = "List Buddy chat history")
    @GetMapping
    public ChatHistoryPage history(@PathVariable UUID userId,
                                   @RequestParam(required = false) Long before,
                                   @RequestParam(required = false) Integer limit) {
        userGuard.requireUser(userId);
        return conversations.getHistory(conversations.find(userId), before, limit);
    }

    private record ResolvedPage(BuddyPage page, String label) {
    }

    /** Builds the page from saved data (read only); a default routine must be the user's own. */
    private ResolvedPage resolve(User user, BuddyPageRef ref) {
        BuddyPage page;
        DefaultRoutine.RoutineTypeEnum routineType = null;
        switch (ref.kind()) {
            case TODAY -> page = new BuddyPage.Today(ref.date());
            case REFLECTION -> page = new BuddyPage.Reflection(ref.date(), reflectionService.getView(user, ref.date()));
            case DEFAULT_ROUTINE -> {
                DefaultRoutine routine = defaultRoutineRepository.findById(ref.routineId())
                        .filter(r -> r.getUser() != null && user.getId().equals(r.getUser().getId()))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Default routine not found"));
                routineType = routine.getRoutineType();
                page = new BuddyPage.DefaultRoutine(routine.getId());
            }
            case PERSONAL_TARGET -> page = new BuddyPage.PersonalTarget();
            default -> page = new BuddyPage.Other();
        }
        return new ResolvedPage(page, BuddyPageLabel.of(page, routineType));
    }

    private static BuddyMessageResponse response(String text, GoalProposalView proposal, BuddyTurn turn) {
        List<BuddyChangeView> changes = turn.changeScopes().stream().map(BuddyChangeView::from).toList();
        return new BuddyMessageResponse(text, proposal, changes, turn.todoDeletion());
    }

    private static String requireMessage(String message) {
        String trimmed = message == null ? "" : message.trim();
        if (trimmed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message must not be blank");
        }
        if (trimmed.length() > MAX_MESSAGE_CHARS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message must be at most " + MAX_MESSAGE_CHARS + " characters");
        }
        return trimmed;
    }
}
