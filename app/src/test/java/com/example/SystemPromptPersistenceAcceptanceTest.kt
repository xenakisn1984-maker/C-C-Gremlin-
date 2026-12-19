package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.ComfyChairDatabase
import com.example.data.local.LmLinkNodeEntity
import com.example.data.local.UserPreferencesRepository
import com.example.ui.ComfyChairViewModel
import com.example.ui.components.CustomAiPersona
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SystemPromptPersistenceAcceptanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun viewModel(): ComfyChairViewModel =
        ViewModelProvider(composeRule.activity)[ComfyChairViewModel::class.java]

    private fun pumpUi(iterations: Int = 20, sleepMs: Long = 20L) {
        repeat(iterations) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(sleepMs)
        }
        composeRule.waitForIdle()
    }

    @Test
    fun systemPrompt_saveAndNamedPromptPersistAcrossMenuReopen_andStockPersonasRemoved() {
        val vm = viewModel()
        vm.setOptimisticOnboardingForTest(true)
        composeRule.waitForIdle()

        // Navigate to LM Chat tab
        composeRule.onNodeWithTag("bottom_nav_chat").performClick()
        composeRule.waitForIdle()

        // Open System Prompt menu
        composeRule.onNodeWithTag("open_system_prompt_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // Verify removed stock personas are NOT shown in the sheet
        assertEquals(0, composeRule.onAllNodesWithText("ComfyUI Prompt Architect").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Wan / LTX Motion Director").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Creative Writer & Worldbuilder").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Node Graph & Workflow Assistant").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("General LM Studio Assistant").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Code, Math & MCP Specialist").fetchSemanticsNodes().size)

        // Enter a brand-new custom system prompt and save it as a named prompt
        val customPromptText = "You are a terse robotics assistant. Always reply in bullet points."
        composeRule.onNodeWithTag("system_prompt_input")
            .performScrollTo()
            .performTextClearance()
        composeRule.onNodeWithTag("system_prompt_input")
            .performTextInput(customPromptText)
        composeRule.onNodeWithTag("custom_persona_name_input")
            .performScrollTo()
            .performTextInput("Robotics Brief")
        composeRule.onNodeWithTag("save_custom_persona_button")
            .performScrollTo()
            .performClick()
        pumpUi()

        // Close the menu via Save button as well
        composeRule.onNodeWithTag("save_llm_tuning_button")
            .performScrollTo()
            .performClick()
        pumpUi()

        assertEquals(customPromptText, vm.llmChatUiState.value.systemPrompt)
        assertTrue(
            "Saved system prompt must remain in ViewModel list",
            vm.savedSystemPrompts.value.any { it.title == "Robotics Brief" && it.systemPrompt == customPromptText }
        )

        // Switch away to Settings and back to Chat, then reopen the System Prompt menu in the same chat
        composeRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bottom_nav_chat").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_system_prompt_chip")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Both the active prompt text inside the editor AND the saved prompt chip must still be present
        val savedId = vm.savedSystemPrompts.value.first { it.title == "Robotics Brief" }.id
        composeRule.onNodeWithTag("saved_prompt_chip_$savedId").assertIsDisplayed()
        composeRule.onNodeWithTag("system_prompt_input")
            .performScrollTo()
            .assertIsDisplayed()
        assertTrue(
            "Reopened sheet must display the saved custom prompt text",
            composeRule.onAllNodesWithText(customPromptText).fetchSemanticsNodes().isNotEmpty()
        )

        // Verify DataStore actually persisted both activeSystemPrompt and savedSystemPrompts
        val persisted = runBlocking {
            UserPreferencesRepository(composeRule.activity.applicationContext).preferencesFlow.first()
        }
        assertEquals(customPromptText, persisted.activeSystemPrompt)
        assertTrue(
            "Saved prompt must be durably persisted in DataStore",
            persisted.savedSystemPrompts.any { it.title == "Robotics Brief" && it.systemPrompt == customPromptText }
        )
    }

    @Test
    fun systemPrompt_survivesLmNodeBackgroundSyncAndModelSelection_andAllowsEmptyClear() {
        val vm = viewModel()
        val mockLm = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        mockLm.createContext("/v1/models") { ex ->
            val body = """{"data":[{"id":"qwen2.5-coder-14b","state":"loaded"},{"id":"llama-3.2-vision","state":"not-loaded"}]}"""
                .toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        mockLm.start()

        try {
            val baseUrl = "http://127.0.0.1:${mockLm.address.port}"
            vm.saveLmNode(
                LmLinkNodeEntity(
                    name = "Mock LM Studio",
                    baseUrl = baseUrl,
                    connectionMode = "LAN",
                    isActive = true
                ),
                makeActive = true
            )
            pumpUi(iterations = 40, sleepMs = 25L)

            // Save a custom system prompt via ViewModel
            val expectedPrompt = "Answer strictly in JSON with keys summary and next_steps."
            vm.updateLmNodeTuning(
                temperature = 0.35f,
                maxTokens = 3072,
                topP = 0.85f,
                systemPrompt = expectedPrompt
            )
            pumpUi(iterations = 25, sleepMs = 20L)

            // Trigger background sync & model switch + test draft ping (all previously clobbered systemPrompt!)
            vm.selectActiveLmModel("llama-3.2-vision")
            vm.refreshLmLink()
            runBlocking {
                val active = vm.activeLmNode.value!!
                vm.testLmNodeDraft(
                    LmLinkNodeEntity(
                        id = active.id,
                        name = active.name,
                        baseUrl = active.baseUrl,
                        connectionMode = active.connectionMode,
                        preferredModelId = "qwen2.5-coder-14b"
                    )
                )
            }
            pumpUi(iterations = 35, sleepMs = 25L)

            // Active state AND Room database row must still preserve the exact custom system prompt
            assertEquals(expectedPrompt, vm.llmChatUiState.value.systemPrompt)
            val dbNode = runBlocking {
                ComfyChairDatabase.getInstance(composeRule.activity.applicationContext)
                    .lmLinkDao()
                    .getAllLmNodesOnce()
                    .first { it.baseUrl == baseUrl }
            }
            assertEquals(expectedPrompt, dbNode.systemPrompt)
            assertEquals(0.35f, dbNode.temperature, 0.001f)
            assertEquals(3072, dbNode.maxTokens)

            // Intentionally clearing the system prompt to "" must persist "" and NOT snap back to default
            vm.updateLmNodeTuning(
                temperature = 0.35f,
                maxTokens = 3072,
                topP = 0.85f,
                systemPrompt = ""
            )
            pumpUi(iterations = 20, sleepMs = 20L)
            assertEquals("", vm.llmChatUiState.value.systemPrompt)
            val persistedPrefs = runBlocking {
                UserPreferencesRepository(composeRule.activity.applicationContext).preferencesFlow.first()
            }
            assertEquals("", persistedPrefs.activeSystemPrompt)

            // Save and delete custom saved prompts
            vm.saveCustomSystemPrompt(
                CustomAiPersona(
                    id = "custom_1",
                    title = "Strict Reviewer",
                    badge = "Saved",
                    systemPrompt = "Review code for subtle race conditions only.",
                    temperature = 0.2f
                ),
                applyImmediately = true
            )
            pumpUi(iterations = 15, sleepMs = 20L)
            assertEquals("Review code for subtle race conditions only.", vm.llmChatUiState.value.systemPrompt)
            val savedId = vm.savedSystemPrompts.value.first { it.title == "Strict Reviewer" }.id
            vm.deleteCustomSystemPrompt(savedId)
            pumpUi(iterations = 15, sleepMs = 20L)
            assertTrue(vm.savedSystemPrompts.value.none { it.id == savedId })
        } finally {
            runCatching {
                runBlocking {
                    val dao = ComfyChairDatabase.getInstance(composeRule.activity.applicationContext).lmLinkDao()
                    dao.getAllLmNodesOnce().forEach { dao.deleteLmNode(it.id) }
                }
            }
            mockLm.stop(0)
        }
    }
}
