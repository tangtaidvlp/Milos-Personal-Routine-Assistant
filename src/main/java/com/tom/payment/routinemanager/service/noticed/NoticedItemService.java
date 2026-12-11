package com.tom.payment.routinemanager.service.noticed;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.tom.payment.routinemanager.config.NoticedProperties;
import com.tom.payment.routinemanager.dto.NoticedItemsView;
import com.tom.payment.routinemanager.funcs.NoticedItemRules;
import com.tom.payment.routinemanager.funcs.NoticedPatternRules;
import com.tom.payment.routinemanager.model.AppEvent;
import com.tom.payment.routinemanager.model.AppEventKind;
import com.tom.payment.routinemanager.model.NoticedItem;
import com.tom.payment.routinemanager.model.NoticedStatus;
import com.tom.payment.routinemanager.model.User;
import com.tom.payment.routinemanager.repository.AppEventRepository;
import com.tom.payment.routinemanager.repository.NoticedItemRepository;
import com.tom.payment.routinemanager.repository.UserRepository;
import com.tom.payment.routinemanager.service.UserTimeService;
import com.tom.payment.routinemanager.service.activity.ActivityHistoryService;

import lombok.RequiredArgsConstructor;

/** "What Buddy noticed" (specs/F021-buddy-shared-context): the daily pattern check, and what the user sees and clears. */
@Service
@RequiredArgsConstructor
public class NoticedItemService {

    static final int LOOK_BACK_DAYS = 2 * NoticedPatternRules.WEEK;

    private final NoticedItemRepository repository;
    private final UserRepository userRepository;
    private final ActivityHistoryService historyService;
    private final UserTimeService userTimeService;
    private final NoticedProperties properties;
    private final AppEventRepository appEventRepository;
    private final Clock clock;

    /** Looks at the last 14 finished days, updates the user's items and marks {@code today} as checked. */
    @Transactional
    public void check(User user, LocalDate today) {
        var days = historyService.dayOutcomes(user, today.minusDays(LOOK_BACK_DAYS), today.minusDays(1)).days();
        var undone = appEventRepository.findByUserIdAndKindAndOccurredAtGreaterThanEqual(user.getId(),
                AppEventKind.BUDDY_UNDONE, clock.instant().minus(Duration.ofDays(NoticedPatternRules.WEEK))).stream()
                .map(AppEvent::getLocalDate).toList();
        var patterns = NoticedPatternRules.detect(days, undone, properties);
        var changes = NoticedItemRules.reconcile(user.getId(), repository.findByUserId(user.getId()), patterns, today);
        repository.saveAll(changes.save());
        repository.deleteAll(changes.delete());
        User stored = userRepository.findById(user.getId()).orElseThrow();
        stored.setNoticedCheckedOn(today);
    }

    @Transactional(readOnly = true)
    public NoticedItemsView list(User user) {
        List<NoticedItemsView.Item> items = repository
                .findByUserIdAndStatusOrderByNoticedOnDescIdAsc(user.getId(), NoticedStatus.ACTIVE).stream()
                .map(n -> new NoticedItemsView.Item(n.getId(), n.getKind(), n.getText(), n.getNoticedOn()))
                .toList();
        return new NoticedItemsView(items);
    }

    /** 404 when the item is not this user's; clearing a cleared item changes nothing. */
    @Transactional
    public void clear(User user, UUID itemId) {
        NoticedItem item = repository.findByIdAndUserId(itemId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Noticed item not found"));
        clear(item, userTimeService.today(user));
    }

    @Transactional
    public void clearAll(User user) {
        LocalDate today = userTimeService.today(user);
        repository.findByUserIdAndStatusOrderByNoticedOnDescIdAsc(user.getId(), NoticedStatus.ACTIVE)
                .forEach(item -> clear(item, today));
    }

    private static void clear(NoticedItem item, LocalDate today) {
        if (item.getStatus() == NoticedStatus.ACTIVE) {
            item.setStatus(NoticedStatus.CLEARED);
            item.setClearedOn(today);
        }
    }
}
