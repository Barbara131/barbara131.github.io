package com.pippet.app

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTool
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams

/** A tool Pip's brain can use: [props] maps each input name to its JSON schema. */
class AiTool(val name: String, val description: String, val props: Map<String, Map<String, Any>>, val required: List<String> = emptyList())

/** What came back: Pip's words, or [error] in plain language when Claude couldn't be reached. */
class AiReply(val text: String, val error: String? = null)

/**
 * Pip's brain: talks to Claude through Anthropic's official SDK, with Pip's tools.
 * Blocking: call it off the main thread. [run] executes one tool and returns its result as text.
 */
class PipAi(apiKey: String, private val model: String = FAST) {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder().apiKey(apiKey).build()

    fun ask(
        system: String,
        history: List<Pair<Boolean, String>>,
        user: String,
        tools: List<AiTool>,
        run: (String, Map<String, Any?>) -> String,
    ): AiReply {
        val b = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .system(system)
            // A chat companion: low effort keeps replies quick.
            .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
        // On the bigger model, if a safety check declines a turn, let the API retry it on another model instead of failing.
        if (model == SMART) b.addBeta("server-side-fallback-2026-07-01").fallbacksDefault()
        tools.forEach { b.addTool(it.toBeta()) }

        // Earlier turns as plain text, merged so roles alternate and the first one is the user's.
        val turns = mutableListOf<Pair<Boolean, StringBuilder>>()
        for ((pip, t) in history + (false to user)) {
            if (t.isBlank()) continue
            if (turns.isEmpty() && pip) continue
            if (turns.isNotEmpty() && turns.last().first == pip) turns.last().second.append("\n").append(t)
            else turns.add(pip to StringBuilder(t))
        }
        if (turns.isEmpty() || turns.last().first) return AiReply("", "Nothing to answer.")
        turns.forEach { (pip, t) -> if (pip) b.addAssistantMessage(t.toString()) else b.addUserMessage(t.toString()) }

        return try {
            repeat(MAX_ROUNDS) {
                val msg = client.beta().messages().create(b.build())
                val reason = msg.stopReason().orElse(null)
                if (reason == BetaStopReason.REFUSAL) return AiReply("Let's talk about something else.")
                val text = msg.content().filter { it.isText() }.joinToString(" ") { it.asText().text() }.trim()
                val uses = msg.content().filter { it.isToolUse() }.map { it.asToolUse() }
                if (uses.isEmpty() || reason != BetaStopReason.TOOL_USE) {
                    return AiReply(text.ifBlank { "Mm-hm." })
                }
                b.addMessage(msg)
                val results = uses.map { u ->
                    val (out, bad) = try {
                        @Suppress("UNCHECKED_CAST")
                        val input = (u._input().convert(Map::class.java) as? Map<String, Any?>).orEmpty()
                        run(u.name(), input) to false
                    } catch (e: Exception) {
                        "That didn't work: ${e.message}" to true
                    }
                    BetaContentBlockParam.ofToolResult(
                        BetaToolResultBlockParam.builder().toolUseId(u.id()).content(out).isError(bad).build()
                    )
                }
                b.addUserMessageOfContentBlockParams(results)
            }
            AiReply("Done!")
        } catch (e: UnauthorizedException) {
            AiReply("", "Your Claude API key isn't working. Check it in Settings.")
        } catch (e: PermissionDeniedException) {
            AiReply("", "Your Claude API key isn't allowed to do this. Check it in Settings.")
        } catch (e: RateLimitException) {
            AiReply("", "I'm talking too fast. Give me a minute.")
        } catch (e: AnthropicServiceException) {
            val m = e.message.orEmpty()
            AiReply("", if (m.contains("credit", true)) "Your Claude account is out of credit. Top it up at console.anthropic.com."
                else "Claude had a problem (${e.statusCode()}). Try again in a moment.")
        } catch (e: Exception) {
            AiReply("", "I can't reach my brain right now. Are you online?")
        }
    }

    private fun AiTool.toBeta(): BetaTool {
        val p = BetaTool.InputSchema.Properties.builder()
        props.forEach { (k, v) -> p.putAdditionalProperty(k, JsonValue.from(v)) }
        return BetaTool.builder()
            .name(name)
            .description(description)
            .inputSchema(BetaTool.InputSchema.builder().properties(p.build()).required(required).build())
            .build()
    }

    companion object {
        /** Quick and very cheap: the default. */
        const val FAST = "claude-haiku-5-5"
        /** Deeper understanding, about 40 times the cost per message. */
        const val SMART = "claude-opus-5-5"
        private const val MAX_ROUNDS = 5
    }
}
