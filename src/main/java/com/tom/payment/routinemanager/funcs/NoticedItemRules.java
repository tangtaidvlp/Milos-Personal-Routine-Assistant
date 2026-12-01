package com.tom.payment.routinemanager.funcs;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.tom.payment.routinemanager.funcs.NoticedPatternRules.Pattern;
import com.tom.payment.routinemanager.model.NoticedItem;
import com.tom.payment.routinemanager.model.NoticedStatus;

/** How stored noticed items follow today's patterns (specs/F021-buddy-shared-context, data-model §1, research R8). */
public final class NoticedItemRules {

    /** A cleared item that no longer matches is forgotten after this many days. */
    public static final int CLEARED_KEEP_DAYS = 7;

    /** Rows to store (new or changed) and rows to delete. */
    public record Changes(List<NoticedItem> save, List<NoticedItem> delete) {
    }

    private NoticedItemRules() {
    }

    /** Changes the given rows in place where needed and returns what to store and delete. */
    public static Changes reconcile(UUID userId, List<NoticedItem> rows, List<Pattern> patterns, LocalDate today) {
        List<NoticedItem> save = new ArrayList<>();
        List<NoticedItem> delete = new ArrayList<>();

        for (NoticedItem row : rows) {
            Pattern pattern = patterns.stream()
                    .filter(p -> p.kind() == row.getKind() && p.subjectKey().equals(row.getSubjectKey()))
                    .findFirst().orElse(null);
            if (pattern == null) {
                boolean expired = row.getStatus() == NoticedStatus.CLEARED
                        && row.getClearedOn().isBefore(today.minusDays(CLEARED_KEEP_DAYS));
                if (row.getStatus() == NoticedStatus.ACTIVE || expired) {
                    delete.add(row);
                }
            } else if (row.getStatus() == NoticedStatus.ACTIVE) {
                if (refresh(row, pattern)) {
                    save.add(row);
                }
            } else if (afterClear(pattern, row.getClearedOn()) >= pattern.minEvidence()) {
                refresh(row, pattern);
                row.setStatus(NoticedStatus.ACTIVE);
                row.setNoticedOn(today);
                row.setClearedOn(null);
                save.add(row);
            }
        }
        for (Pattern pattern : patterns) {
            boolean stored = rows.stream()
                    .anyMatch(r -> r.getKind() == pattern.kind() && r.getSubjectKey().equals(pattern.subjectKey()));
            if (!stored) {
                NoticedItem item = new NoticedItem();
                item.setUserId(userId);
                item.setKind(pattern.kind());
                item.setSubjectKey(pattern.subjectKey());
                item.setStatus(NoticedStatus.ACTIVE);
                item.setNoticedOn(today);
                refresh(item, pattern);
                save.add(item);
            }
        }
        return new Changes(save, delete);
    }

    private static boolean refresh(NoticedItem row, Pattern pattern) {
        boolean changed = !Objects.equals(row.getText(), pattern.text()) || !Objects.equals(row.getSubjectName(), pattern.subjectName());
        row.setText(pattern.text());
        row.setSubjectName(pattern.subjectName());
        return changed;
    }

    private static long afterClear(Pattern pattern, LocalDate clearedOn) {
        return pattern.evidenceDates().stream().filter(d -> d.isAfter(clearedOn)).count();
    }
}
