package com.ryanmorrisroe.lyriamp.feature.receiver

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.ryanmorrisroe.lyriamp.data.lms.LmsActivePlayerStore
import com.ryanmorrisroe.lyriamp.data.lms.LmsPlayer
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverControllerRegistry
import com.ryanmorrisroe.lyriamp.data.receiver.ReceiverHandoffCoordinator
import com.ryanmorrisroe.lyriamp.data.receiver.receiverTestAssignment
import com.ryanmorrisroe.lyriamp.data.receiver.receiverTestProfile
import com.ryanmorrisroe.lyriamp.data.receiver.FakeReceiverController
import com.ryanmorrisroe.lyriamp.data.receiver.FakeReceiverRepository
import com.ryanmorrisroe.lyriamp.feature.receiver.ReceiverAssignmentScreen
import com.ryanmorrisroe.lyriamp.feature.receiver.ReceiverManagementScreen
import com.ryanmorrisroe.lyriamp.ui.theme.LyriampTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Rule
import org.junit.Test

class ReceiverScreensTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun receiverCanBeCreatedProbedAndEdited() {
        val repository = FakeReceiverRepository()
        val controller = FakeReceiverController()
        val fixture = receiverViewModel(repository, controller)

        try {
            compose.setContent {
                LyriampTheme(dynamicColor = false) {
                    ReceiverManagementScreen(
                        viewModel = fixture.viewModel,
                        endpointKey = null,
                        players = emptyList(),
                        onBack = {},
                        onAssignReceiver = { _, _ -> }
                    )
                }
            }
            compose.onNodeWithText("+ Create receiver").performClick()
            compose.onNodeWithText("Receiver type").assertExists()
            compose.onNodeWithTag("receiver-type-dropdown").assertTextContains("Onkyo")
            compose.onNodeWithText("Receiver name").performTextInput("Living Room")
            compose.onNodeWithText("Receiver IP address").performTextInput("192.0.2.10")
            compose.onNodeWithText("Probe").performClick()
            compose.waitUntil(5_000) { fixture.viewModel.uiState.value.probeResult != null }
            compose.onNodeWithText(
                "Receiver reached. Use the selected type's guidance when assigning an input."
            )
                .assertTextContains("Receiver reached", substring = true)
            compose.onNodeWithText("Save receiver").performClick()
            compose.waitUntil(5_000) {
                fixture.viewModel.uiState.value.receivers.any {
                    it.name == "Living Room" && it.driverId == controller.driverId
                }
            }

            compose.onNodeWithText("Edit").performClick()
            compose.onNodeWithText("Receiver name").performTextClearance()
            compose.onNodeWithText("Receiver name").performTextInput("Den")
            compose.onNodeWithText("Save receiver").performClick()
            compose.waitUntil(5_000) {
                fixture.viewModel.uiState.value.receivers.any { it.name == "Den" }
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun assignmentScreenDisablesAReceiverAssignedToAnotherPlayer() {
        val receiver = receiverTestProfile()
        val repository = FakeReceiverRepository(
            receivers = listOf(receiver),
            assignments = listOf(receiverTestAssignment(playerId = "player-1"))
        )
        val controller = FakeReceiverController()
        val fixture = receiverViewModel(repository, controller)
        val players = listOf(
            LmsPlayer("player-1", "Living Room", "Test", true, true),
            LmsPlayer("player-2", "Kitchen", "Test", true, true)
        )

        try {
            compose.setContent {
                LyriampTheme(dynamicColor = false) {
                    ReceiverAssignmentScreen(
                        viewModel = fixture.viewModel,
                        endpointKey = "http://lms.local:9000",
                        players = players,
                        initialPlayerId = "player-2",
                        initialReceiverId = receiver.id,
                        onBack = {},
                        onManageReceivers = {}
                    )
                }
            }
            compose.waitUntil(5_000) {
                fixture.viewModel.uiState.value.allAssignments.isNotEmpty()
            }
            compose.onNodeWithText("Choose an input source").performClick()
            compose.onNodeWithText("VIDEO6 / PC · 05")
                .assertTextContains("VIDEO6 / PC", substring = true)
            compose.onNodeWithText("VIDEO6 / PC · 05").performClick()
            compose.onNodeWithText("VIDEO6 / PC · 05")
                .assertTextContains("VIDEO6 / PC", substring = true)
            compose.onNodeWithText("VIDEO6 / PC · 05").performClick()
            compose.onNodeWithText("Custom input code").performScrollTo().performClick()
            compose.onNodeWithText("Custom input code").assertExists()
            compose.onNodeWithText("Custom Onkyo input code").performScrollTo().assertExists()

            compose.onNodeWithText(receiver.name).performClick()
            compose.onNodeWithText("${receiver.name} · assigned").assertIsNotEnabled()
        } finally {
            fixture.close()
        }
    }

    private fun receiverViewModel(
        repository: FakeReceiverRepository,
        controller: FakeReceiverController
    ): ReceiverTestFixture {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val registry = ReceiverControllerRegistry(listOf(controller))
        val coordinator = ReceiverHandoffCoordinator(
            activePlayerStore = LmsActivePlayerStore(),
            receiverRepository = repository,
            controllerRegistry = registry,
            scope = scope
        )
        val viewModel = ReceiverManagementViewModel(repository, registry, coordinator)
        val viewModelStore = ViewModelStore()
        viewModelStore.put("receiver-management", viewModel)
        return ReceiverTestFixture(viewModel, viewModelStore, scope)
    }

    private class ReceiverTestFixture(
        val viewModel: ReceiverManagementViewModel,
        private val store: ViewModelStore,
        private val scope: CoroutineScope
    ) : ViewModelStoreOwner {
        override val viewModelStore: ViewModelStore get() = store

        fun close() {
            store.clear()
            scope.cancel()
        }
    }
}
