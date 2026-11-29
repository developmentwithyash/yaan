package com.yaan.feature.actions

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.domain.model.ActionProposal
import com.yaan.core.domain.model.ActionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ActionsViewModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `handles approve modify reject and undo inside active undo window`() = runTest {
        var nowMs = 1_000L
        val initial = listOf(
            ActionProposal(
                id = "act-1",
                title = "Send weekly digest email",
                summary = "Draft summary for team",
                actionType = ActionType.DRAFT_EMAIL
            ),
            ActionProposal(
                id = "act-2",
                title = "Reschedule design sync",
                summary = "Move to 3 PM",
                actionType = ActionType.RESCHEDULE_MEETING
            )
        )

        val vm = ActionsViewModel(
            dispatchers = TestCoroutineDispatchers(),
            initialProposals = initial,
            undoWindowMs = 5_000L,
            clockNowMs = { nowMs }
        )

        // Modify act-1 payload
        vm.onIntent(ActionsIntent.ModifyAction("act-1", updatedTitle = "Send Q4 digest", updatedSummary = "Updated recipient list"))
        val modified = vm.state.value.proposals.first { it.id == "act-1" }
        assertEquals("Send Q4 digest", modified.title)
        assertEquals("Updated recipient list", modified.summary)

        // Approve act-1
        vm.onIntent(ActionsIntent.ApproveAction("act-1"))
        assertEquals(ActionDecision.APPROVED, vm.state.value.decisions["act-1"])
        assertTrue(vm.state.value.proposals.first { it.id == "act-1" }.isExecuted)

        // Reject act-2 and then undo within window
        vm.onIntent(ActionsIntent.RejectAction("act-2"))
        assertEquals(ActionDecision.REJECTED, vm.state.value.decisions["act-2"])
        assertTrue("act-2" in vm.state.value.rejectedIds)

        nowMs += 2_000L
        vm.onIntent(ActionsIntent.UndoDecision("act-2"))
        assertEquals(ActionDecision.PENDING, vm.state.value.decisions["act-2"])
        assertFalse("act-2" in vm.state.value.rejectedIds)

        // Undo after window expires -> locked decision stays
        nowMs += 6_000L
        vm.onIntent(ActionsIntent.UndoDecision("act-1"))
        assertEquals(ActionDecision.APPROVED, vm.state.value.decisions["act-1"])
        assertTrue(vm.state.value.proposals.first { it.id == "act-1" }.isExecuted)
    }
}
