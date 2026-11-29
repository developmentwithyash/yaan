package com.yaan.feature.actions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.domain.model.ActionProposal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Manages action proposals across approval, payload modification, rejection, and timed undo windows (#155).
 */
class ActionsViewModel(
    private val dispatchers: CoroutineDispatchers,
    initialProposals: List<ActionProposal> = emptyList(),
    private val undoWindowMs: Long = DEFAULT_UNDO_WINDOW_MS,
    private val clockNowMs: () -> Long = { nowInstant().toEpochMilliseconds() },
) : ViewModel() {

    private data class UndoSnapshot(
        val previousProposal: ActionProposal,
        val previousDecision: ActionDecision,
        val expiresAtMs: Long,
    )

    private val undoSnapshots = mutableMapOf<String, UndoSnapshot>()

    private val _state = MutableStateFlow(
        ActionsState(
            proposals = initialProposals,
            decisions = initialProposals.associate { it.id to ActionDecision.PENDING },
        )
    )
    val state = _state.asStateFlow()

    fun onIntent(intent: ActionsIntent) {
        when (intent) {
            is ActionsIntent.LoadProposals -> {
                undoSnapshots.clear()
                _state.update {
                    ActionsState(
                        proposals = intent.proposals,
                        decisions = intent.proposals.associate { p -> p.id to ActionDecision.PENDING },
                    )
                }
            }
            is ActionsIntent.ApproveAction -> applyDecision(intent.id, ActionDecision.APPROVED, executed = true)
            is ActionsIntent.RejectAction -> applyDecision(intent.id, ActionDecision.REJECTED, executed = false)
            is ActionsIntent.ModifyAction -> modifyProposal(intent)
            is ActionsIntent.UndoDecision -> undoLastDecision(intent.id)
        }
    }

    private fun applyDecision(id: String, decision: ActionDecision, executed: Boolean) {
        val nowMs = clockNowMs()
        viewModelScope.launch(dispatchers.main) {
            _state.update { current ->
                val target = current.proposals.find { it.id == id } ?: return@update current
                val previousDecision = current.decisions[id] ?: ActionDecision.PENDING
                undoSnapshots[id] = UndoSnapshot(
                    previousProposal = target,
                    previousDecision = previousDecision,
                    expiresAtMs = nowMs + undoWindowMs,
                )

                val updatedProposals = current.proposals.map { p ->
                    if (p.id == id) p.copy(isExecuted = executed) else p
                }
                val updatedDecisions = current.decisions + (id to decision)
                val updatedRejected = if (decision == ActionDecision.REJECTED) {
                    current.rejectedIds + id
                } else {
                    current.rejectedIds - id
                }

                current.copy(
                    proposals = updatedProposals,
                    decisions = updatedDecisions,
                    rejectedIds = updatedRejected,
                    undoableIds = current.undoableIds + id,
                )
            }
        }
    }

    private fun modifyProposal(intent: ActionsIntent.ModifyAction) {
        val nowMs = clockNowMs()
        viewModelScope.launch(dispatchers.main) {
            _state.update { current ->
                val target = current.proposals.find { it.id == intent.id } ?: return@update current
                val previousDecision = current.decisions[intent.id] ?: ActionDecision.PENDING
                undoSnapshots[intent.id] = UndoSnapshot(
                    previousProposal = target,
                    previousDecision = previousDecision,
                    expiresAtMs = nowMs + undoWindowMs,
                )

                val updatedProposals = current.proposals.map { p ->
                    if (p.id == intent.id) {
                        p.copy(
                            title = intent.updatedTitle?.takeIf { it.isNotBlank() } ?: p.title,
                            summary = intent.updatedSummary?.takeIf { it.isNotBlank() } ?: p.summary,
                        )
                    } else {
                        p
                    }
                }
                current.copy(
                    proposals = updatedProposals,
                    undoableIds = current.undoableIds + intent.id,
                )
            }
        }
    }

    private fun undoLastDecision(id: String) {
        val nowMs = clockNowMs()
        val snapshot = undoSnapshots[id] ?: return
        if (nowMs > snapshot.expiresAtMs) {
            undoSnapshots.remove(id)
            _state.update { it.copy(undoableIds = it.undoableIds - id) }
            return
        }

        undoSnapshots.remove(id)
        viewModelScope.launch(dispatchers.main) {
            _state.update { current ->
                val updatedProposals = current.proposals.map { p ->
                    if (p.id == id) snapshot.previousProposal else p
                }
                val updatedDecisions = current.decisions + (id to snapshot.previousDecision)
                val updatedRejected = if (snapshot.previousDecision == ActionDecision.REJECTED) {
                    current.rejectedIds + id
                } else {
                    current.rejectedIds - id
                }
                current.copy(
                    proposals = updatedProposals,
                    decisions = updatedDecisions,
                    rejectedIds = updatedRejected,
                    undoableIds = current.undoableIds - id,
                )
            }
        }
    }

    companion object {
        const val DEFAULT_UNDO_WINDOW_MS: Long = 10_000L
    }
}
