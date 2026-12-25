package com.expensetracker.app.ai

import android.content.Context
import android.util.Log
import com.expensetracker.app.domain.model.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Runs the finance agent against the on-device Qwen GGUF. Mirrors the callback
 * contract of [FinanceAgent.chat] so the chat UI and view model stay the same.
 */
class LocalFinanceAgent(context: Context) {

    private val appContext = context.applicationContext
    private val financeAgent = FinanceAgent(appContext)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private data class ToolCall(val name: String, val arguments: String)

    suspend fun chat(
        userMessage: String,
        history: List<Pair<String, String>> = emptyList(),
        onContent: (String) -> Unit = {},
        onReasoning: (String) -> Unit = {},
        onStepStart: (Int) -> Unit = {},
        onToolCall: (String, String) -> Unit = { _, _ -> },
        shouldStop: () -> Boolean = { false },
    ): String = withContext(Dispatchers.IO) {
        if (LocalModelStore.chatModel(appContext) == null) {
            return@withContext "AI error: No local model is downloaded yet. Open Agent settings or Local Models and download one."
        }
        val chatModel = LocalModelStore.chatModel(appContext)!!
        val modelPath = LocalModelStore.modelFile(appContext, chatModel).absolutePath
        val forceNonThinking = chatModel.id == LocalModelStore.QWEN3.id
        if (!LocalLlmEngine.ensureLoaded(modelPath)) {
            return@withContext "AI error: Couldn't load the local model file."
        }

        val messages = mutableListOf<Pair<String, String>>()
        messages += "system" to buildSystemPrompt()
        history.forEach { (role, text) ->
            if (text.isNotBlank()) {
                messages += (if (role == "user") "user" else "assistant") to text
            }
        }
        messages += "user" to userMessage

        val maxSteps = 8
        for (step in 0 until maxSteps) {
            if (shouldStop()) return@withContext ""
            onStepStart(step)
            val prompt = LocalLlmEngine.renderPrompt(
                messages,
                addAssistant = true,
                forceNonThinking = forceNonThinking,
            )
            val output = LocalLlmEngine.generate(prompt, modelPath = modelPath, maxTokens = 512)
            if (shouldStop()) return@withContext ""

            val call = parseToolCall(output)
            if (call == null) {
                val answer = stripToolMarkup(output).trim()
                    .ifBlank { "I couldn't put together an answer for that. Try asking again." }
                onContent(answer)
                return@withContext answer
            }

            messages += "assistant" to output.trim()
            onToolCall(call.name, call.arguments)
            val result = try {
                financeAgent.executeTool(call.name, call.arguments)
            } catch (e: Exception) {
                """{"error": "${(e.message ?: "Tool failed").replace("\"", "'")}"}"""
            }
            val clipped = if (result.length > 2400) result.take(2400) + "…(truncated)" else result
            messages += "user" to "TOOL RESULT (${call.name}):\n$clipped"
            Log.d("LocalFinanceAgent", "step $step tool=${call.name} args=${call.arguments.take(80)}")
        }

        "I gathered the data but couldn't wrap up the answer. Try a narrower question, like \"food spending this month\"."
    }

    private fun buildSystemPrompt(): String {
        val categories = Category.entries.joinToString(", ") { it.displayName }
        return """
You are a helpful finance assistant inside an Android expense tracker app.
Today is ${LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy"))}.

Use the tools below to get real data before answering. Never guess numbers.
Only call tools that are listed. Call at most ONE tool per reply.

TOOLS:
- get_transactions(period, type, category, search, limit)
  period: today | this_week | this_month | last_month | last_30_days | all_time
  type: INCOME | EXPENSE (optional)
  category: $categories (optional)
  search: text to match title/alias/bank (optional)
  limit: integer, keep it small (default 8)
- get_spending_summary(period): income and expense totals
- get_category_breakdown(period): expenses by category
- set_category(transactionId, category)
- set_alias(originalTitle, alias)
- set_note(transactionId, note)
- exclude_transaction(transactionId)
- delete_transaction(transactionId)
- add_ignored_sender(sender)

TO CALL A TOOL, reply with ONLY this JSON and nothing else:
```json
{"tool":"get_transactions","arguments":{"period":"this_month","limit":8}}
```

After a tool call you will receive a TOOL RESULT. When you have enough
information, reply to the user directly in plain markdown without any tool JSON.
Be concise and use the user's currency symbol when known.
""".trimIndent()
    }

    private fun stripToolMarkup(text: String): String {
        val withoutBlocks = text
            .replace(Regex("<tool_call>.*?</tool_call>", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("```(?:json)?\\s*\\{[\\s\\S]*?\"(?:tool|name)\"[\\s\\S]*?```"), "")
        val idx = withoutBlocks.indexOf("{\"tool\"")
        return if (idx >= 0) withoutBlocks.substring(0, idx) else withoutBlocks
    }

    private fun parseToolCall(output: String): ToolCall? {
        val candidates = mutableListOf<String>()
        Regex("<tool_call>(.*?)</tool_call>", RegexOption.DOT_MATCHES_ALL)
            .findAll(output)
            .forEach { candidates += it.groupValues[1].trim() }
        Regex("```(?:json)?\\s*([\\s\\S]*?)```")
            .findAll(output)
            .forEach { candidates += it.groupValues[1].trim() }
        if (candidates.isEmpty()) {
            val idx = output.indexOf("{\"tool\"").takeIf { it >= 0 } ?: output.indexOf("{\"name\"")
            if (idx >= 0) {
                val end = output.lastIndexOf('}')
                if (end > idx) candidates += output.substring(idx, end + 1)
            }
        }

        for (raw in candidates) {
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: continue
            val name = (obj["tool"] ?: obj["name"] ?: obj["function"])
                ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
                ?.takeIf { it.isNotBlank() } ?: continue
            val argsElement = obj["arguments"] ?: obj["args"] ?: obj["parameters"] ?: obj["input"]
            val args = when (argsElement) {
                null -> "{}"
                is JsonObject -> argsElement.toString()
                is JsonPrimitive -> if (argsElement.isString) argsElement.content else argsElement.toString()
                else -> argsElement.toString()
            }
            return ToolCall(name, normalizeArguments(args))
        }
        return null
    }

    private fun normalizeArguments(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "{}"
        return runCatching {
            val element = json.parseToJsonElement(trimmed)
            if (element is JsonObject) element.toString() else "{}"
        }.getOrDefault("{}")
    }
}
