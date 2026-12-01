package com.expensetracker.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalSerializationApi::class)
class AiClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            redactHeader("Authorization")
            level = HttpLoggingInterceptor.Level.HEADERS
        })
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        // Tools depend on defaults such as type="function" and type="object".
        // Omitting them makes strict OpenAI-compatible gateways reject the call.
        encodeDefaults = true
    }

    suspend fun complete(
        settings: AiSettingsStore,
        messages: List<ChatMessageData>,
        tools: List<ToolFunctionDef>? = null,
        onContentDelta: (String) -> Unit = {},
        onReasoningDelta: (String) -> Unit = {},
        shouldStop: () -> Boolean = { false },
    ): AiCompletion = withContext(Dispatchers.IO) {
        val baseUrl = settings.baseUrl.trim().removeSuffix("/")
        val apiKey = settings.apiKey.trim()

        val request = ChatRequest(
            model = settings.model,
            messages = messages,
            temperature = 0.2,
            tools = tools?.map { ToolWrapper("function", it) },
            stream = settings.responseStreaming,
            reasoningEffort = settings.reasoningEffortFor(settings.model).takeUnless {
                it == AiSettingsStore.REASONING_EFFORT_AUTO
            },
        )

        val body = json.encodeToString(ChatRequest.serializer(), request)
            .toRequestBody("application/json".toMediaType())

        val requestBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .post(body)
            .addHeader("Content-Type", "application/json")
        if (apiKey.isNotBlank()) requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        val httpRequest = requestBuilder.build()

        Log.d(
            "AiAgent",
            "→ API request: POST $baseUrl/chat/completions  model=${settings.model}  stream=${settings.responseStreaming}  tools=${tools?.size ?: 0}  reasoning=${settings.reasoningEffortFor(settings.model)}  msgs=${messages.size}",
        )
        try {
            client.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    val providerError = runCatching {
                        json.decodeFromString(ApiErrorEnvelope.serializer(), errorBody).error
                    }.getOrNull()
                    val requestId = response.header("x-request-id") ?: response.header("x-task-id")
                    val detail = providerError?.message?.takeIf { it.isNotBlank() }
                        ?: errorBody.take(240)
                    val error = buildString {
                        append("HTTP ${response.code}: $detail")
                        providerError?.param?.takeIf { it.isNotBlank() }?.let { append(" (parameter: $it)") }
                        providerError?.type?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                        if (response.code == 400 && providerError?.param.isNullOrBlank()) {
                            append(" · Provider did not identify the rejected field")
                        }
                        requestId?.let { append(" · Request ID: $it") }
                    }

                    return@withContext AiCompletion(null, null, error)
                }

                if (!settings.responseStreaming) {
                    val responseBody = response.body?.string()
                        ?: return@withContext AiCompletion(null, null, "Empty response body")
                    return@withContext try {
                        val parsed = json.decodeFromString(ChatResponse.serializer(), responseBody)
                        val message = parsed.choices.firstOrNull()?.message
                        message?.content?.let(onContentDelta)
                        AiCompletion(message?.content, message?.toolCalls, null)
                    } catch (e: Exception) {
                        AiCompletion(null, null, e.localizedMessage ?: "Could not read response")
                    }
                }

                val reader = response.body?.byteStream()?.bufferedReader()
                    ?: return@withContext AiCompletion(null, null, "Empty response body")

                val contentBuilder = StringBuilder()
                val toolCallMap = mutableMapOf<Int, Pair<String, StringBuilder>>()
                val toolCallIds = mutableMapOf<Int, String>()
                val toolCallNames = mutableMapOf<Int, String>()
                var chunkCount = 0
                val startTime = System.currentTimeMillis()
                var firstChunkTime = 0L

                reader.use { r ->
                    while (true) {
                        if (shouldStop()) break
                        val line = r.readLine() ?: break
                        if (!line.startsWith("data: ")) continue
                        val data = line.removePrefix("data: ").trim()
                        if (data == "[DONE]") break

                        chunkCount++
                        if (firstChunkTime == 0L) {
                            firstChunkTime = System.currentTimeMillis()
                            Log.d("AiClient", "First chunk at ${firstChunkTime - startTime}ms")
                        }

                        try {
                            val chunk = json.decodeFromString(StreamChunk.serializer(), data)
                            val delta = chunk.choices.firstOrNull()?.delta ?: continue

                            delta.content?.takeIf { it.isNotEmpty() }?.let {
                                contentBuilder.append(it)
                                onContentDelta(it)
                            }

                            delta.reasoningContent?.let {
                                onReasoningDelta(it)
                            }

                            delta.toolCalls?.forEach { tc ->
                                val idx = tc.index ?: 0
                                tc.id?.let { toolCallIds[idx] = it }
                                tc.function?.name?.let { toolCallNames[idx] = it }
                                tc.function?.arguments?.let { arg ->
                                    val existing = toolCallMap[idx]
                                    if (existing == null) {
                                        toolCallMap[idx] = (toolCallNames[idx] ?: "") to StringBuilder(arg)
                                    } else {
                                        existing.second.append(arg)
                                    }
                                }
                            }
                        } catch (_: Exception) { }
                    }
                }

                Log.d("AiClient", "Stream done: $chunkCount chunks in ${System.currentTimeMillis() - startTime}ms, content=${contentBuilder.length} chars")

                val toolCalls = if (toolCallMap.isNotEmpty()) {
                    toolCallMap.toSortedMap().map { (idx, pair) ->
                        ToolCallResponse(
                            // Some gateways stream tool calls without an id. An empty
                            // id makes the follow-up request invalid, so synthesise one.
                            id = toolCallIds[idx]?.takeIf { it.isNotBlank() } ?: "call_$idx",
                            function = ToolCallFunction(
                                name = pair.first,
                                arguments = pair.second.toString(),
                            ),
                        )
                    }
                } else null

                AiCompletion(
                    content = contentBuilder.toString().ifBlank { null },
                    toolCalls = toolCalls,
                    error = null,
                )
            }
        } catch (e: IOException) {
            AiCompletion(null, null, e.localizedMessage ?: e.message ?: "Network error")
        }
    }

    suspend fun testConnection(baseUrl: String, model: String, apiKey: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val normalizedUrl = baseUrl.trim().removeSuffix("/")
            val normalizedKey = apiKey.trim()
            if (normalizedUrl.isBlank() || model.isBlank()) {
                return@withContext ConnectionTestResult(false, 0, "Enter a Base URL and model first")
            }

            val request = ChatRequest(
                model = model.trim(),
                messages = listOf(ChatMessageData(role = "user", content = "Reply with OK.")),
                temperature = 0.0,
                stream = false,
            )
            val body = json.encodeToString(ChatRequest.serializer(), request)
                .toRequestBody("application/json".toMediaType())
            val requestBuilder = Request.Builder()
                .url("$normalizedUrl/chat/completions")
                .post(body)
                .addHeader("Content-Type", "application/json")
            if (normalizedKey.isNotBlank()) requestBuilder.addHeader("Authorization", "Bearer $normalizedKey")
            val httpRequest = requestBuilder.build()
            val pingClient = client.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .callTimeout(20, TimeUnit.SECONDS)
                .build()
            val start = System.currentTimeMillis()
            try {
                pingClient.newCall(httpRequest).execute().use { response ->
                    val elapsed = System.currentTimeMillis() - start
                    if (response.isSuccessful) {
                        ConnectionTestResult(true, elapsed, "Connected (${elapsed}ms)")
                    } else {
                        ConnectionTestResult(false, elapsed, "HTTP ${response.code}: ${response.message}")
                    }
                }
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - start
                ConnectionTestResult(false, elapsed, e.localizedMessage ?: "Connection failed")
            }
        }

    suspend fun fetchModels(baseUrl: String, apiKey: String): ModelListResult = withContext(Dispatchers.IO) {
        val normalizedUrl = baseUrl.trim().removeSuffix("/")
        val normalizedKey = apiKey.trim()
        if (normalizedUrl.isBlank()) {
            return@withContext ModelListResult(emptyList(), "Enter a Base URL first")
        }

        val modelsClient = client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()

        try {
            val requestBuilder = Request.Builder()
                .url("$normalizedUrl/models")
                .get()
                .addHeader("Accept", "application/json")
            if (normalizedKey.isNotBlank()) requestBuilder.addHeader("Authorization", "Bearer $normalizedKey")

            modelsClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    val message = when (response.code) {
                        401 -> "API key required or invalid. Check the API Key field above."
                        403 -> "This API key cannot list models. Check its permissions."
                        404 -> "The /models endpoint was not found. Check the Base URL."
                        else -> "HTTP ${response.code}: ${response.message}"
                    }
                    return@withContext ModelListResult(emptyList(), message)
                }

                val responseBody = response.body?.string()
                    ?: return@withContext ModelListResult(emptyList(), "The provider returned an empty model list")
                val parsed = try {
                    parseModelOptions(responseBody)
                } catch (_: Exception) {
                    return@withContext ModelListResult(emptyList(), "Could not read the model list from this endpoint")
                }

                if (parsed.isEmpty()) {
                    ModelListResult(emptyList(), "No models were returned by this endpoint")
                } else {
                    ModelListResult(
                        models = parsed.keys.toList(),
                        error = null,
                        effortsByModel = parsed,
                    )
                }
            }
        } catch (e: Exception) {
            ModelListResult(emptyList(), e.localizedMessage ?: "Could not load models")
        }
    }

    /**
     * Reads `/models` tolerantly: providers expose reasoning support in a few
     * different shapes, and most expose nothing at all.
     */
    private fun parseModelOptions(body: String): LinkedHashMap<String, List<String>?> {
        val out = LinkedHashMap<String, List<String>?>()
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"]?.jsonArray ?: return out
        data.forEach { element ->
            val obj = (element as? JsonObject) ?: return@forEach
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim()
            if (id.isNullOrBlank()) return@forEach
            out[id] = reasoningLevels(obj)
        }
        val sorted = out.entries.sortedBy { it.key }
        return LinkedHashMap<String, List<String>?>().apply {
            sorted.forEach { put(it.key, it.value) }
        }
    }

    private fun reasoningLevels(obj: JsonObject): List<String>? {
        fun JsonElement.strings(): List<String>? = (this as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }

        listOf(
            "reasoning_efforts",
            "supported_reasoning_efforts",
            "reasoning_effort_values",
        ).forEach { key ->
            obj[key]?.strings()?.takeIf { it.isNotEmpty() }?.let { return it.normalizeLevels() }
        }

        when (val reasoning = obj["reasoning"]) {
            is JsonArray -> reasoning.strings()?.takeIf { it.isNotEmpty() }?.let {
                return it.normalizeLevels()
            }
            is JsonObject -> {
                listOf("efforts", "levels", "values", "supported_efforts").forEach { key ->
                    reasoning[key]?.strings()?.takeIf { it.isNotEmpty() }?.let {
                        return it.normalizeLevels()
                    }
                }
                return null
            }
            else -> Unit
        }

        obj["supported_parameters"]?.strings()?.let { params ->
            val supportsReasoning = params.any {
                it == "reasoning" || it == "reasoning_effort" || it == "include_reasoning"
            }
            return if (supportsReasoning) null else emptyList()
        }

        return null
    }

    private fun List<String>.normalizeLevels(): List<String> {
        // Keep whatever the provider advertises, including levels this app has
        // never heard of ("max", "xhigh", …). Only drop duplicates and "auto",
        // which is our own sentinel for "omit the field".
        return map { it.lowercase().trim() }
            .filter { it.isNotEmpty() && it != "auto" }
            .distinct()
    }
}

data class AiCompletion(
    val content: String?,
    val toolCalls: List<ToolCallResponse>?,
    val error: String?,
)

data class ConnectionTestResult(
    val connected: Boolean,
    val elapsedMs: Long,
    val message: String,
)

data class ModelListResult(
    val models: List<String>,
    val error: String?,
    /**
     * Reasoning levels each model advertises. A null value means the provider
     * said nothing, so the app falls back to the standard ladder; an empty list
     * means the model explicitly does not accept a reasoning effort.
     */
    val effortsByModel: Map<String, List<String>?> = emptyMap(),
)

@Serializable
data class ChatMessageData(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls")
    val toolCalls: List<ToolCallData>? = null,
    @SerialName("tool_call_id")
    val toolCallId: String? = null,
)

@Serializable
data class ToolCallData(
    val id: String,
    val type: String = "function",
    val function: ToolCallFunctionData,
)

@Serializable
data class ToolCallFunctionData(
    val name: String,
    val arguments: String,
)

@Serializable
data class ToolFunctionDef(
    val name: String,
    val description: String,
    val parameters: ToolParams,
)

@Serializable
data class ToolParams(
    val type: String = "object",
    val properties: Map<String, ToolProperty> = emptyMap(),
    val required: List<String> = emptyList(),
)

@Serializable
data class ToolProperty(
    val type: String? = null,
    val description: String? = null,
    val enum: List<String>? = null,
)

@Serializable
data class ToolWrapper(
    val type: String = "function",
    val function: ToolFunctionDef,
)

@Serializable
data class ToolCallResponse(
    val id: String,
    val type: String = "function",
    val function: ToolCallFunction,
)

@Serializable
data class ToolCallFunction(
    val name: String,
    val arguments: String,
)

@Serializable
private data class ChatRequest(
    val model: String,
    val messages: List<ChatMessageData>,
    val temperature: Double = 0.2,
    val tools: List<ToolWrapper>? = null,
    val stream: Boolean = false,
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
)

@Serializable
private data class ApiErrorEnvelope(val error: ApiError? = null) {
    @Serializable
    data class ApiError(
        val message: String? = null,
        val param: String? = null,
        val type: String? = null,
    )
}

@Serializable
private data class ModelListResponse(val data: List<ModelDescriptor> = emptyList()) {
    @Serializable
    data class ModelDescriptor(val id: String? = null)
}

@Serializable
private data class ChatResponse(val choices: List<ResponseChoice> = emptyList()) {
    @Serializable
    data class ResponseChoice(val message: ResponseMessage)

    @Serializable
    data class ResponseMessage(
        val content: String? = null,
        @SerialName("tool_calls") val toolCalls: List<ToolCallResponse>? = null,
    )
}

@Serializable
private data class StreamChunk(val choices: List<StreamChoice>) {
    @Serializable
    data class StreamChoice(val delta: StreamDelta, val finishReason: String? = null) {
        @Serializable
        data class StreamDelta(
            val content: String? = null,
            @kotlinx.serialization.SerialName("reasoning_content") val reasoningContent: String? = null,
            @kotlinx.serialization.SerialName("tool_calls") val toolCalls: List<StreamToolCall>? = null,
        ) {
            @Serializable
            data class StreamToolCall(
                val index: Int? = null,
                val id: String? = null,
                val type: String? = null,
                val function: StreamToolFunction? = null,
            ) {
                @Serializable
                data class StreamToolFunction(
                    val name: String? = null,
                    val arguments: String? = null,
                )
            }
        }
    }
}
