package cn.antares.helldiver_trainer.data.wiki.assistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * 资料库助手结构化 JSON 回复载荷。
 */
data class WikiReplyPayload(
    val answer: String,
    val evidenceRefs: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val found: Boolean? = null,
)

/**
 * 模型原始输出的解析结果，分离 `<think>` 思考过程、最终回复正文与结构化 JSON 载荷。
 */
data class ParsedAssistantOutput(
    val hasThinking: Boolean,
    val isThinkingInProgress: Boolean,
    val thinkingContent: String,
    val replyContent: String,
    val wikiReply: WikiReplyPayload? = null,
)

private const val THINK_OPEN_TAG = "<think>"
private const val THINK_CLOSE_TAG = "</think>"

// 预编译各字段正则，避免流式输出每到达一个 token 都重复构建 Regex 实例
private val ANSWER_STRING_REGEX = Regex("(?:^|[{,\\s])\"answer\"\\s*:\\s*\"")
private val EVIDENCE_REFS_ARRAY_REGEX = Regex("""(?:^|[{,\s])"evidenceRefs"\s*:\s*\[""")
private val KEYWORDS_ARRAY_REGEX = Regex("""(?:^|[{,\s])"keywords"\s*:\s*\[""")
private val FOUND_BOOLEAN_REGEX =
    Regex("""(?:^|[{,\s])"found"\s*:\s*(true|false)(?=[,}\s]|$)""")

/**
 * 解析模型输出的 `<think>...</think>` 区块以及后续的资料库 JSON（含流式半截输出与 Markdown 围栏容错）。
 */
fun parseAssistantOutput(rawContent: String, isStreaming: Boolean): ParsedAssistantOutput {
    if (rawContent.isBlank()) {
        return ParsedAssistantOutput(
            hasThinking = isStreaming,
            isThinkingInProgress = isStreaming,
            thinkingContent = "",
            replyContent = "",
        )
    }

    val openIdx = rawContent.indexOf(THINK_OPEN_TAG)
    val closeIdx = rawContent.indexOf(THINK_CLOSE_TAG)

    if (openIdx != -1) {
        val rawAfterOpen = rawContent.substring(openIdx + THINK_OPEN_TAG.length)
        val afterOpen = rawAfterOpen.trimStart().let { trimmed ->
            if (trimmed.startsWith(THINK_OPEN_TAG)) {
                trimmed.removePrefix(THINK_OPEN_TAG)
            } else {
                rawAfterOpen
            }
        }
        val closeAfterOpen = afterOpen.indexOf(THINK_CLOSE_TAG)
        return if (closeAfterOpen != -1) {
            val reply = afterOpen.substring(closeAfterOpen + THINK_CLOSE_TAG.length).trimStart()
            ParsedAssistantOutput(
                hasThinking = true,
                isThinkingInProgress = false,
                thinkingContent = afterOpen.substring(0, closeAfterOpen).trim(),
                replyContent = reply,
                wikiReply = parseWikiReplyPayload(reply, isStreaming),
            )
        } else {
            val cleanedThinking = stripPartialSuffix(afterOpen, THINK_CLOSE_TAG, isStreaming)
                .trimStart('\n', '\r')
            ParsedAssistantOutput(
                hasThinking = true,
                isThinkingInProgress = isStreaming,
                thinkingContent = cleanedThinking,
                replyContent = "",
            )
        }
    }

    if (closeIdx != -1) {
        val reply = rawContent.substring(closeIdx + THINK_CLOSE_TAG.length).trimStart()
        return ParsedAssistantOutput(
            hasThinking = true,
            isThinkingInProgress = false,
            thinkingContent = rawContent.substring(0, closeIdx).trim(),
            replyContent = reply,
            wikiReply = parseWikiReplyPayload(reply, isStreaming),
        )
    }

    val trimmedStart = rawContent.trimStart()
    if (isStreaming && THINK_OPEN_TAG.startsWith(trimmedStart)) {
        return ParsedAssistantOutput(
            hasThinking = true,
            isThinkingInProgress = true,
            thinkingContent = "",
            replyContent = "",
        )
    }

    return ParsedAssistantOutput(
        hasThinking = false,
        isThinkingInProgress = false,
        thinkingContent = "",
        replyContent = rawContent,
        wikiReply = parseWikiReplyPayload(rawContent, isStreaming),
    )
}

private fun parseWikiReplyPayload(replyContent: String, isStreaming: Boolean): WikiReplyPayload? {
    val candidate = stripMarkdownJsonFence(replyContent)
    if (candidate.isEmpty()) return null

    val parsedObject = runCatching { Json.parseToJsonElement(candidate) }.getOrNull() as? JsonObject
    if (parsedObject != null &&
        ("answer" in parsedObject ||
                "evidenceRefs" in parsedObject ||
                "keywords" in parsedObject ||
                "found" in parsedObject)
    ) {
        val answer = runCatching { parsedObject["answer"]?.jsonPrimitive?.contentOrNull }
            .getOrNull()
            .orEmpty()
        val evidenceRefs = parsedObject.extractStringList("evidenceRefs")
        val keywords = parsedObject.extractStringList("keywords")
        val found = runCatching { parsedObject["found"]?.jsonPrimitive?.booleanOrNull }.getOrNull()
        return WikiReplyPayload(
            answer = answer,
            evidenceRefs = evidenceRefs,
            keywords = keywords,
            found = found,
        )
    }

    if (candidate.startsWith("{")) {
        val answer = extractStreamingJsonString(candidate, ANSWER_STRING_REGEX)
        val evidenceRefs = extractStreamingJsonStringArray(candidate, EVIDENCE_REFS_ARRAY_REGEX)
        val keywords = extractStreamingJsonStringArray(candidate, KEYWORDS_ARRAY_REGEX)
        val found = extractStreamingJsonBoolean(candidate, FOUND_BOOLEAN_REGEX)
        if (answer != null || evidenceRefs.isNotEmpty() || keywords.isNotEmpty() || found != null) {
            return WikiReplyPayload(
                answer = answer.orEmpty(),
                evidenceRefs = evidenceRefs,
                keywords = keywords,
                found = found,
            )
        }
        if (isStreaming) {
            return WikiReplyPayload(answer = "")
        }
    }

    return null
}

private fun JsonObject.extractStringList(key: String): List<String> =
    this[key]
        ?.let { elem -> runCatching { elem.jsonArray }.getOrNull() }
        ?.mapNotNull { item ->
            runCatching { item.jsonPrimitive.contentOrNull }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        }
        .orEmpty()

private fun stripMarkdownJsonFence(text: String): String {
    val trimmed = text.trim()
    if (!trimmed.startsWith("```")) return trimmed
    val firstNewline = trimmed.indexOf('\n')
    if (firstNewline == -1) return trimmed
    val body = trimmed.substring(firstNewline + 1)
    val closingFence = body.lastIndexOf("```")
    return if (closingFence != -1) {
        body.substring(0, closingFence).trim()
    } else {
        body.trim()
    }
}

private fun extractStreamingJsonString(json: String, fieldRegex: Regex): String? {
    val match = fieldRegex.find(json) ?: return null
    val (decoded, _) = readJsonStringContent(json, match.range.last + 1)
    return decoded
}

private fun extractStreamingJsonBoolean(json: String, fieldRegex: Regex): Boolean? {
    val match = fieldRegex.find(json) ?: return null
    return match.groupValues[1].toBooleanStrictOrNull()
}

private fun extractStreamingJsonStringArray(json: String, fieldRegex: Regex): List<String> {
    val match = fieldRegex.find(json) ?: return emptyList()
    var i = match.range.last + 1
    val items = mutableListOf<String>()
    while (i < json.length) {
        val ch = json[i]
        when {
            ch == ']' -> break
            ch.isWhitespace() || ch == ',' -> i++
            ch == '"' -> {
                val (value, nextIndex) = readJsonStringContent(json, i + 1)
                if (nextIndex == -1) break
                if (value.isNotBlank()) {
                    items.add(value)
                }
                i = nextIndex
            }

            else -> break
        }
    }
    return items
}

private fun readJsonStringContent(json: String, startIndex: Int): Pair<String, Int> {
    val sb = StringBuilder()
    var i = startIndex
    while (i < json.length) {
        val ch = json[i]
        if (ch == '"') {
            return sb.toString() to (i + 1)
        }
        if (ch == '\\') {
            if (i + 1 >= json.length) {
                return sb.toString() to -1
            }
            when (val next = json[i + 1]) {
                '"' -> {
                    sb.append('"')
                    i += 2
                }

                '\\' -> {
                    sb.append('\\')
                    i += 2
                }

                '/' -> {
                    sb.append('/')
                    i += 2
                }

                'n' -> {
                    sb.append('\n')
                    i += 2
                }

                'r' -> {
                    sb.append('\r')
                    i += 2
                }

                't' -> {
                    sb.append('\t')
                    i += 2
                }

                'b' -> {
                    sb.append('\b')
                    i += 2
                }

                'f' -> {
                    sb.append('\u000C')
                    i += 2
                }

                'u' -> {
                    if (i + 5 >= json.length) {
                        return sb.toString() to -1
                    }
                    val code = json.substring(i + 2, i + 6).toIntOrNull(16)
                    if (code != null) {
                        sb.append(code.toChar())
                        i += 6
                    } else {
                        sb.append('u')
                        i += 2
                    }
                }

                else -> {
                    sb.append(next)
                    i += 2
                }
            }
        } else {
            sb.append(ch)
            i++
        }
    }
    return sb.toString() to -1
}

private fun stripPartialSuffix(text: String, tag: String, isStreaming: Boolean): String {
    if (!isStreaming || text.isEmpty()) return text
    val maxOverlap = minOf(text.length, tag.length - 1)
    for (len in maxOverlap downTo 1) {
        if (text.endsWith(tag.substring(0, len))) {
            return text.dropLast(len)
        }
    }
    return text
}
