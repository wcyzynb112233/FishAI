package com.fish.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = Color(0xFF0F1115), modifier = Modifier.fillMaxSize()) {
                    ChatScreen()
                }
            }
        }
    }
}

@Composable
fun ChatScreen() {
    var inputText by remember { mutableStateOf(TextFieldValue("")) }
    val messages = remember { mutableStateListOf<Pair<String, Boolean>>() }
    var isStreaming by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = if (msg.second) Arrangement.End else Arrangement.Start
                ) {
                    Text(
                        text = msg.first,
                        color = Color.White,
                        modifier = Modifier
                            .background(
                                if (msg.second) Color(0xFF2B6CFF) else Color(0xFF1C2027),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(12.dp)
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("说点什么…", color = Color.Gray) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF2B6CFF),
                    unfocusedBorderColor = Color.Gray,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    if (inputText.text.isNotBlank() && !isStreaming) {
                        val userMsg = inputText.text
                        messages.add(Pair(userMsg, true))
                        messages.add(Pair("", false))
                        inputText = TextFieldValue("")
                        isStreaming = true
                        fetchAI(userMsg, messages.size - 1, messages, scope) { isStreaming = false }
                    }
                },
                enabled = !isStreaming
            ) {
                Text(if (isStreaming) "等…" else "发送")
            }
        }
    }
}

fun fetchAI(userMsg: String, aiIndex: Int, messages: MutableList<Pair<String, Boolean>>, scope: CoroutineScope, onDone: () -> Unit) {
    val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    val json = JSONObject().apply {
        put("model", "glm-4-flash")
        put("stream", true)
        put("messages", org.json.JSONArray().put(JSONObject().apply {
            put("role", "user"); put("content", userMsg)
        }))
    }

    val request = Request.Builder()
        .url("https://open.bigmodel.cn/api/paas/v4/chat/completions")
        .header("Authorization", "Bearer 973dad7583a14af1b314c8bb44c0f832")  // ⚠️ 这里填你的 Key
        .post(json.toString().toRequestBody("application/json".toMediaType()))
        .build()

    scope.launch(Dispatchers.IO) {
        try {
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val reader = BufferedReader(InputStreamReader(response.body?.byteStream()))
                var line = reader.readLine()
                var fullText = ""
                while (line != null) {
                    if (line.startsWith("data: ")) {
                        val data = line.substring(6)
                        if (data != "[DONE]") {
                            try {
                                val content = JSONObject(data)
                                    .getJSONArray("choices").getJSONObject(0)
                                    .getJSONObject("delta").optString("content", "")
                                if (content.isNotEmpty()) {
                                    fullText += content
                                    withContext(Dispatchers.Main) {
                                        messages[aiIndex] = Pair(fullText, false)
                                    }
                                }
                            } catch (_: Exception) {}
                        }
                    }
                    line = reader.readLine()
                }
            } else {
                withContext(Dispatchers.Main) {
                    messages[aiIndex] = Pair("API 错误: ${response.code}", false)
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                messages[aiIndex] = Pair("网络错误: ${e.message}", false)
            }
        } finally {
            withContext(Dispatchers.Main) { onDone() }
        }
    }
}
