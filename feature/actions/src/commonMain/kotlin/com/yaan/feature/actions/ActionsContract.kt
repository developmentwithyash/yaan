package com.yaan.feature.actions

import com.yaan.core.domain.model.ActionProposal

enum class ActionDecision {
    PENDING,
    APPROVED,
    REJECTED,
}

data class ActionsState(
    val proposals: List<ActionProposal> = emptyList(),
    val decisions: Map<String, ActionDecision> = emptyMap(),
    val rejectedIds: Set<String> = emptySet(),
    val undoableIds: Set<String> = emptySet(),
    val isExecuting: Boolean = false,
)

sealed interface ActionsIntent {
    data class LoadProposals(val proposals: List<ActionProposal>) : ActionsIntent
    data class ApproveAction(val id: String) : ActionsIntent
    data class ModifyAction(
        val id: String,
        val updatedTitle: String? = null,
        val updatedSummary: String? = null,
    ) : ActionsIntent
    data class RejectAction(val id: String) : ActionsIntent
    data class UndoDecision(val id: String) : ActionsIntent
}
