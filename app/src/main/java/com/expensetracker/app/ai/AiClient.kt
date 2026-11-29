package com.expensetracker.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }

    suspend fun complete(
        settings: AiSettingsStore,
        messages: List<ChatMessageData>,
        tools: List<ToolFunctionDef>? = null,
        onContentDelta: (String) -> Unit = {},
        onReasoningDelta: (String) -> Unit = {},
    ): AiCompletion = withContext(Dispatchers.IO) {
        val baseUrl = settings.baseUrl.trim().removeSuffix("/")
        val apiKey = settings.apiKey.trim()

        val request = ChatRequest(
            model = settings.model,
            messages = messages,
            temperature = 0.2,
            tools = tools?.map { ToolWrapper("function", it) },
            stream = settings.responseStreaming,
        )

        val body = json.encodeToString(ChatRequest.serializer(), request)
            .toRequestBody("application/json".toMediaType())

        val requestBuilder = Request.Builder()
            .url("$baseUrl/chat/completions")
            .post(body)
            .addHeader("Content-Type", "application/json")
        if (apiKey.isNotBlank()) requestBuilder.addHeader("Authorization", "Bearer $apiKey")
        val httpRequest = requestBuilder.build()

        Log.d("AiAgent", "→ API request: POST $baseUrl/chat/completions  model=${settings.model}  stream=true  msgs=${messages.size}")
        try {
            client.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    return@withContext AiCompletion(null, null, "HTTP ${response.code}: ${errorBody.take(300)}")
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

                            delta.content?.let {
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
                            id = toolCallIds[idx] ?: "call_$idx",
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
)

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
