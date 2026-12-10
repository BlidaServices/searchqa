package com.mshmsdin.captionsearch.youtube

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

private enum class AiProvider { GEMINI, DUCKAI }

private data class SrtBlock(val index: Int, val start: String, val end: String, val text: String) {
    fun toSrt(): String = "$index\n$start --> $end\n$text\n"
    fun charCount(): Int = toSrt().length
}

private const val DEFAULT_DUCK_BASE = "http://127.0.0.1:8080/v1"
private const val DUCK_INPUT_CHAR_LIMIT = 16000 // observed practical limit per message
private const val PROMPT_OVERHEAD_BUDGET = 3500
private const val DUCK_CHUNK_CHARS = DUCK_INPUT_CHAR_LIMIT - PROMPT_OVERHEAD_BUDGET // ~12500

private fun estimateTokens(chars: Int): Int = (chars / 4.0).toInt().coerceAtLeast(1)

private fun parseSrtOrVtt(raw: String): List<SrtBlock> {
    val text = raw.replace("\r\n", "\n").replace("\r", "\n").trim()
    if (text.isBlank()) return emptyList()
    val lines = text.split("\n")
    val blocks = mutableListOf<SrtBlock>()
    var i = 0
    val timeRe = Regex("""(\d{2}:\d{2}:\d{2}[,.]\d{3})\s*-->\s*(\d{2}:\d{2}:\d{2}[,.]\d{3})""")
    var idx = 1
    while (i < lines.size) {
        val line = lines[i].trim()
        val m = timeRe.find(line)
        if (m != null) {
            val start = m.groupValues[1].replace(',', '.').substring(0, 8) // HH:MM:SS
            val end = m.groupValues[2].replace(',', '.').substring(0, 8)
            i++
            val buf = mutableListOf<String>()
            while (i < lines.size) {
                val l = lines[i].trimEnd()
                if (l.isBlank()) { i++; break }
                if (timeRe.containsMatchIn(l)) break
                val cleaned = l.replace(Regex("<[^>]+>"), "").trim()
                if (cleaned.isNotEmpty() && !cleaned.all { it.isDigit() }) buf.add(cleaned)
                i++
            }
            val body = buf.joinToString(" ").trim()
            if (body.isNotEmpty()) {
                blocks.add(SrtBlock(idx++, start, end, body))
            }
        } else {
            i++
        }
    }
    return blocks
}

private fun splitBlocks(blocks: List<SrtBlock>, maxChars: Int): List<List<SrtBlock>> {
    if (blocks.isEmpty()) return emptyList()
    val chunks = mutableListOf<List<SrtBlock>>()
    var cur = mutableListOf<SrtBlock>()
    var curChars = 0
    for (b in blocks) {
        val bc = b.charCount() + 1
        if (cur.isNotEmpty() && curChars + bc > maxChars) {
            chunks.add(cur)
            cur = mutableListOf()
            curChars = 0
        }
        cur.add(b)
        curChars += bc
        // if a single block is huge, force it alone (still may exceed but unavoidable)
        if (curChars > maxChars && cur.size == 1) {
            chunks.add(cur)
            cur = mutableListOf()
            curChars = 0
        }
    }
    if (cur.isNotEmpty()) chunks.add(cur)
    // reindex within chunk for readability
    return chunks.map { chunk -> chunk.mapIndexed { i, b -> b.copy(index = i + 1) } }
}

private fun buildSeoPrompt(
    channelName: String,
    videoId: String,
    videoTitle: String,
    durationSeconds: Int,
    captions: String
): String = """أنت محلل محتوى عربي متخصص في استخراج SEO من فيديوهات/بثوث يوتيوب اعتمادًا على (العنوان + الكابشن/SRT الموقّت).

المهمة:
حلّل المقطع المُعطى وأخرج نتيجة JSON فقط (بدون أي شرح خارج JSON) حسب المخطط أدناه.

قواعد إلزامية:
1) لا تخترع معلومات غير موجودة في الكابشن/العنوان.
2) استخدم اللغة العربية الواضحة، واجعل الصياغة طبيعية وقابلة للبحث (SEO).
3) لكل عنصر زمني يجب أن يكون هناك توقيت محدد (start_time و end_time) مأخوذ من الكابشن/SRT.
4) صنّف كل عنصر زمني:
   - item_type = "question": عندما يكون المحتوى يصلح كسؤال بحثي وله جواب واضح من الكابشن.
   - item_type = "topic": عندما يكون المقطع مجرد موضوع/محور يتم التحدث عنه وليس سؤالًا وجوابًا.
5) إذا كان item_type = "question":
   - اكتب "text" بصيغة سؤال SEO واضح.
   - املأ "answer_hint_from_caption" بملخص جواب قصير مستخرج من الكابشن.
6) إذا كان item_type = "topic":
   - اكتب "text" كعنوان/وصف موضوع واضح.
   - اجعل "answer_hint_from_caption" = null (لا حاجة لجواب).
7) التوقيتات يجب أن تكون سلسلة مترابطة بدون فجوات:
   - رتّب timed_seo_items زمنيًا من البداية إلى النهاية.
   - ممنوع القفز الزمني الكبير (مثل 10 دقائق، 20 دقيقة، نصف ساعة، ساعة).
   - يجب أن يبدأ العنصر التالي عند نهاية العنصر السابق تقريبًا (فجوة مسموحة صغيرة جدًا بسبب فروقات SRT فقط، بحد أقصى 5 ثوانٍ).
   - غطِّ المقطع كسلسلة متصلة قدر الإمكان من البداية إلى النهاية.
   - إذا وُجد صمت/جزء بدون كابشن فعليًا، اذكر ذلك في coverage_notes ولا تترك قفزًا غير مبرر.
8) استخرج SEO للعنوان وأعد صياغة العنوان إلى عدة أسئلة بحثية.
9) اقترح عناوين مناسبة للمقطع اعتمادًا على الكابشن (عناوين قابلة للنشر/SEO).
10) حلّل الكابشن واستخرج المواضيع/الكيانات البارزة في المقطع (مثل هاشتاغات/محاور) مع نسبة مئوية لكل عنصر.
   - قد يكون العنصر: شخص، فرقة، طائفة، شركة، مجال، دولة، حزب، حدث، مناظرة، تجارة، منتج، فكرة، مكان، أو أي محور آخر ظاهر في المحتوى.
   - لا تقيّد التصنيف بنوع واحد؛ استخرج ما هو بارز فعلًا في الكابشن.
   - لكل عنصر اذكر النوع (topic_type) بشكل مختصر وواضح.
   - اجعل النسب نسب حضور/هيمنة تقريبية داخل المقطع.
   - اجعل مجموع النسب = 100% (قرّب الأرقام عند الحاجة).
11) إذا لم تتوفر معلومة، ضع null أو [] حسب الحقل.
12) أخرج JSON صالحًا فقط، بدون أي نص إضافي.

المخطط المطلوب:
{
  "video_id": "string",
  "channel_name": "string",
  "duration_seconds": 0,
  "original_title": "string",
  "title_seo": "string",
  "title_seo_questions": ["string"],
  "suggested_titles_from_caption": ["string"],
  "dominant_topics": [{"topic":"string","topic_type":"string","percentage":0,"evidence_keywords":["string"]}],
  "timed_seo_items": [{"item_type":"question|topic","text":"string","start_time":"HH:MM:SS","end_time":"HH:MM:SS","answer_hint_from_caption":"string or null","keywords":["string"]}],
  "coverage_notes": "string or null",
  "hashtags": ["string"]
}

قيود الجودة:
- title_seo_questions: من 3 إلى 7 أسئلة.
- suggested_titles_from_caption: من 5 إلى 10 عناوين.
- dominant_topics: من 3 إلى 8 عناصر مرتبة تنازليًا حسب النسبة.
- timed_seo_items: سلسلة زمنية متصلة تغطي المقطع بدون فجوات كبيرة أو قفزات.
- لا تكرار حرفي في الأسئلة/العناوين/العناصر الزمنية.
- answer_hint_from_caption يكون نصًا عندما item_type = "question"، وnull عندما item_type = "topic".

حلّل هذا المقطع وأعد JSON فقط حسب المخطط المطلوب.

channel_name: $channelName
video_id: $videoId
video_title: $videoTitle
duration_seconds: $durationSeconds

captions_srt_or_timed_text:
$captions"""

private fun httpGetJson(urlStr: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 30000): String {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection)
    conn.requestMethod = "GET"
    conn.connectTimeout = timeoutMs
    conn.readTimeout = timeoutMs
    headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val body = stream?.bufferedReader()?.use(BufferedReader::readText) ?: ""
    conn.disconnect()
    if (code !in 200..299) error("HTTP $code: ${body.take(300)}")
    return body
}

private fun httpPostJson(urlStr: String, jsonBody: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 180000): String {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection)
    conn.requestMethod = "POST"
    conn.doOutput = true
    conn.connectTimeout = 30000
    conn.readTimeout = timeoutMs
    conn.setRequestProperty("Content-Type", "application/json")
    headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
    conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val body = stream?.bufferedReader()?.use(BufferedReader::readText) ?: ""
    conn.disconnect()
    if (code !in 200..299) error("HTTP $code: ${body.take(500)}")
    return body
}

private fun fetchDuckModels(baseUrl: String): List<String> {
    val url = baseUrl.trimEnd('/') + "/models"
    val body = httpGetJson(url)
    val obj = JSONObject(body)
    val arr = obj.optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<String>()
    for (i in 0 until arr.length()) {
        val id = arr.optJSONObject(i)?.optString("id")?.trim().orEmpty()
        if (id.isNotEmpty()) out.add(id)
    }
    return out
}

private fun callDuckAi(baseUrl: String, model: String, prompt: String): String {
    val url = baseUrl.trimEnd('/') + "/chat/completions"
    val payload = JSONObject().apply {
        put("model", model)
        if (model.startsWith("tinfoil/")) put("reasoning_effort", "low")
        put("temperature", 0.2)
        put("messages", JSONArray().apply {
            put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            })
        })
    }
    val body = httpPostJson(url, payload.toString(), timeoutMs = 180000)
    val obj = JSONObject(body)
    val choices = obj.optJSONArray("choices") ?: error("No choices in response")
    return choices.optJSONObject(0)
        ?.optJSONObject("message")
        ?.optString("content")
        ?.trim()
        .orEmpty()
        .ifEmpty { error("Empty response content") }
}

private fun callGemini(apiKey: String, model: String, prompt: String): String {
    val url = "https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent?key=${apiKey.trim()}"
    val payload = JSONObject().apply {
        put("contents", JSONArray().apply {
            put(JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().apply { put("text", prompt) })
                })
            })
        })
        put("generationConfig", JSONObject().apply {
            put("temperature", 0.2)
            put("maxOutputTokens", 8192)
        })
    }
    val body = httpPostJson(url, payload.toString(), timeoutMs = 180000)
    val obj = JSONObject(body)
    val cand = obj.optJSONArray("candidates")?.optJSONObject(0) ?: error("No candidates")
    val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: error("No parts")
    val sb = StringBuilder()
    for (i in 0 until parts.length()) {
        val t = parts.optJSONObject(i)?.optString("text").orEmpty()
        if (t.isNotEmpty()) sb.append(t)
    }
    return sb.toString().trim().ifEmpty { error("Empty Gemini response") }
}

private fun extractJsonObject(text: String): JSONObject {
    val t = text.trim()
    // direct
    try { return JSONObject(t) } catch (_: Throwable) {}
    // fenced
    val fenced = Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(t)?.groupValues?.get(1)
    if (fenced != null) {
        try { return JSONObject(fenced.trim()) } catch (_: Throwable) {}
    }
    // first { ... last }
    val start = t.indexOf('{')
    val end = t.lastIndexOf('}')
    if (start >= 0 && end > start) {
        return JSONObject(t.substring(start, end + 1))
    }
    error("لم يتم العثور على JSON في الرد")
}

private fun mergeSeoResults(results: List<JSONObject>, videoId: String, channel: String, title: String, duration: Int): JSONObject {
    if (results.isEmpty()) error("No results")
    if (results.size == 1) return results.first()
    val base = JSONObject(results.first().toString())
    val allItems = JSONArray()
    val seen = HashSet<String>()
    for (r in results) {
        val items = r.optJSONArray("timed_seo_items") ?: continue
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val key = (it.optString("start_time") + "|" + it.optString("end_time") + "|" + it.optString("text")).trim()
            if (key.isNotBlank() && seen.add(key)) allItems.put(it)
        }
    }
    base.put("video_id", videoId)
    base.put("channel_name", channel)
    base.put("duration_seconds", duration)
    base.put("original_title", title)
    base.put("timed_seo_items", allItems)
    val notes = results.mapNotNull { it.optString("coverage_notes").takeIf { s -> s.isNotBlank() && s != "null" } }
    if (notes.isNotEmpty()) base.put("coverage_notes", ("Merged ${results.size} chunks. " + notes.joinToString(" | ")).take(1000))
    return base
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiExtractSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val prefs = remember { context.getSharedPreferences("captionsearch_ai", Context.MODE_PRIVATE) }

    var provider by remember { mutableStateOf(if (prefs.getString("provider", "DUCKAI") == "GEMINI") AiProvider.GEMINI else AiProvider.DUCKAI) }
    var duckBase by remember { mutableStateOf(prefs.getString("duck_base", DEFAULT_DUCK_BASE) ?: DEFAULT_DUCK_BASE) }
    var duckModel by remember { mutableStateOf(prefs.getString("duck_model", "gpt-6-luna") ?: "gpt-6-luna") }
    var geminiKey by remember { mutableStateOf(prefs.getString("gemini_key", "") ?: "") }
    var geminiModel by remember { mutableStateOf(prefs.getString("gemini_model", "gemini-flash-lite-latest") ?: "gemini-flash-lite-latest") }

    var channelName by remember { mutableStateOf("") }
    var videoId by remember { mutableStateOf("") }
    var videoTitle by remember { mutableStateOf("") }
    var durationSeconds by remember { mutableStateOf("0") }

    var fileName by remember { mutableStateOf<String?>(null) }
    var srtText by remember { mutableStateOf("") }
    var blocks by remember { mutableStateOf<List<SrtBlock>>(emptyList()) }

    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsLoading by remember { mutableStateOf(false) }
    var modelsError by remember { mutableStateOf<String?>(null) }
    var showModels by remember { mutableStateOf(false) }

    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var resultJson by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val (name, text) = withContext(Dispatchers.IO) {
                    val name = uri.lastPathSegment ?: "captions"
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    name to text
                }
                fileName = name
                srtText = text
                blocks = parseSrtOrVtt(text)
                // try infer video id from filename
                val base = name.substringAfterLast('/').substringBeforeLast('.')
                if (videoId.isBlank()) videoId = base
                error = null
                progress = "تم تحميل الملف: ${blocks.size} مقطع"
            } catch (t: Throwable) {
                error = t.message ?: "فشل قراءة الملف"
            }
        }
    }

    fun savePrefs() {
        prefs.edit()
            .putString("provider", provider.name)
            .putString("duck_base", duckBase)
            .putString("duck_model", duckModel)
            .putString("gemini_key", geminiKey)
            .putString("gemini_model", geminiModel)
            .apply()
    }

    ModalBottomSheet(onDismissRequest = { if (!running) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text("استخراج SEO (Gemini / Duck.ai)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = provider == AiProvider.DUCKAI, onClick = { provider = AiProvider.DUCKAI }, label = { Text("Duck.ai") })
                FilterChip(selected = provider == AiProvider.GEMINI, onClick = { provider = AiProvider.GEMINI }, label = { Text("Gemini") })
            }

            Spacer(Modifier.height(8.dp))
            if (provider == AiProvider.DUCKAI) {
                OutlinedTextField(value = duckBase, onValueChange = { duckBase = it }, label = { Text("Duck API Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = duckModel, onValueChange = { duckModel = it }, label = { Text("النموذج") }, singleLine = true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        modelsLoading = true; modelsError = null
                        scope.launch {
                            try {
                                val list = withContext(Dispatchers.IO) { fetchDuckModels(duckBase) }
                                models = list
                                showModels = list.isNotEmpty()
                                if (list.isEmpty()) modelsError = "لا توجد نماذج"
                            } catch (t: Throwable) {
                                modelsError = t.message ?: "فشل جلب النماذج"
                            } finally { modelsLoading = false }
                        }
                    }, enabled = !modelsLoading) {
                        if (modelsLoading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) else Text("النماذج")
                    }
                }
                if (showModels && models.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("اختر نموذجًا:", style = MaterialTheme.typography.labelMedium)
                    Column {
                        models.forEach { m ->
                            TextButton(onClick = { duckModel = m; showModels = false }) { Text(m) }
                        }
                    }
                }
                modelsError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(4.dp))
                val chunkChars = DUCK_CHUNK_CHARS
                Text("حد الإدخال التقريبي: ${DUCK_INPUT_CHAR_LIMIT} حرف/رسالة (~${estimateTokens(DUCK_INPUT_CHAR_LIMIT)} توكن). التقسيم: ~${chunkChars} حرف كابشن/جزء.", style = MaterialTheme.typography.bodySmall)
            } else {
                OutlinedTextField(value = geminiKey, onValueChange = { geminiKey = it }, label = { Text("Gemini API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = geminiModel, onValueChange = { geminiModel = it }, label = { Text("النموذج (Gemini)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            Text("ملف SRT/VTT", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { filePicker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }, enabled = !running) { Text("اختيار ملف") }
                Spacer(Modifier.width(8.dp))
                Text(fileName ?: "لم يتم اختيار ملف", style = MaterialTheme.typography.bodySmall)
            }
            if (blocks.isNotEmpty()) {
                Text("المقاطع: ${blocks.size} | الأحرف: ${srtText.length} (~${estimateTokens(srtText.length)} توكن)", style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = channelName, onValueChange = { channelName = it }, label = { Text("اسم القناة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = videoId, onValueChange = { videoId = it }, label = { Text("video_id") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = videoTitle, onValueChange = { videoTitle = it }, label = { Text("عنوان الفيديو") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = durationSeconds, onValueChange = { durationSeconds = it.filter { c -> c.isDigit() } }, label = { Text("المدة (ثواني)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    savePrefs()
                    error = null; resultJson = ""
                    val dur = durationSeconds.toIntOrNull() ?: 0
                    val blks = blocks
                    if (blks.isEmpty()) { error = "اختر ملف SRT/VTT أولًا"; return@Button }
                    if (provider == AiProvider.GEMINI && geminiKey.isBlank()) { error = "أدخل مفتاح Gemini"; return@Button }
                    running = true
                    scope.launch {
                        try {
                            val chunkChars = if (provider == AiProvider.DUCKAI) DUCK_CHUNK_CHARS else 30000
                            val chunks = splitBlocks(blks, chunkChars)
                            val results = mutableListOf<JSONObject>()
                            for ((i, chunk) in chunks.withIndex()) {
                                val captionText = chunk.joinToString("\n") { it.toSrt() }
                                val prompt = buildSeoPrompt(channelName, videoId, videoTitle, dur, captionText)
                                progress = "جزء ${i + 1}/${chunks.size} | أحرف الكابشن=${captionText.length} (~${estimateTokens(captionText.length)} توكن) | أحرف الطلب=${prompt.length} (~${estimateTokens(prompt.length)} توكن)"
                                val raw = withContext(Dispatchers.IO) {
                                    if (provider == AiProvider.DUCKAI) callDuckAi(duckBase, duckModel, prompt)
                                    else callGemini(geminiKey, geminiModel, prompt)
                                }
                                val obj = extractJsonObject(raw)
                                // force known fields
                                obj.put("video_id", videoId)
                                obj.put("channel_name", channelName)
                                obj.put("duration_seconds", dur)
                                obj.put("original_title", videoTitle)
                                results.add(obj)
                                if (provider == AiProvider.DUCKAI && i < chunks.lastIndex) {
                                    // small pause to avoid burst
                                    kotlinx.coroutines.delay(1500)
                                }
                            }
                            val merged = mergeSeoResults(results, videoId, channelName, videoTitle, dur)
                            resultJson = merged.toString(2)
                            progress = "اكتمل: ${chunks.size} جزء/أجزاء | عناصر زمنية=${merged.optJSONArray("timed_seo_items")?.length() ?: 0}"
                        } catch (t: Throwable) {
                            error = t.message ?: "فشل"
                        } finally { running = false }
                    }
                }, enabled = !running) { Text(if (running) "جارٍ..." else "تشغيل") }

                if (resultJson.isNotBlank()) {
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(resultJson)) }) { Text("نسخ JSON") }
                }
            }

            if (progress.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(progress, style = MaterialTheme.typography.bodySmall)
            }
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (resultJson.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("النتيجة:", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(value = resultJson, onValueChange = {}, modifier = Modifier.fillMaxWidth(), minLines = 6, maxLines = 18, readOnly = true)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
