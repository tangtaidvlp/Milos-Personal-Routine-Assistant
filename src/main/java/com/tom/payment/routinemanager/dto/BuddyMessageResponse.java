package com.tom.payment.routinemanager.dto;

import java.util.List;

/** Buddy's reply. {@code goalProposal} and {@code todoDeletion} are returned once and never stored. */
public record BuddyMessageResponse(String reply, GoalProposalView goalProposal, List<BuddyChangeView> changes,
        List<TodoRef> todoDeletion) {
}
