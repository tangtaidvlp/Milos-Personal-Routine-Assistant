package com.tom.payment.routinemanager.dto;

import java.util.List;

/** Buddy's reply. {@code goalProposal} is returned once and never stored. */
public record BuddyMessageResponse(String reply, GoalProposalView goalProposal, List<BuddyChangeView> changes) {
}
