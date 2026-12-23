package com.example.data.network

import com.example.data.model.ChannelItem
import java.security.MessageDigest

object M3uParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")

    fun parse(content: String): List<ChannelItem> {
        val lines = content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val result = mutableListOf<ChannelItem>()

        var pendingName = ""
        var pendingGroup = "عمومی"
        var pendingLogo: String? = null
        var pendingCountry: String? = null
        var pendingLang: String? = null
        var pendingId: String? = null

        for (line in lines) {
            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val attrs = mutableMapOf<String, String>()
                    attrRegex.findAll(line).forEach { match ->
                        attrs[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
                    }
                    val commaIdx = line.lastIndexOf(',')
                    val titleFromComma = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                        line.substring(commaIdx + 1).trim()
                    } else ""

                    pendingName = titleFromComma.ifEmpty { attrs["tvg-name"].orEmpty() }.ifEmpty { "کانال زنده" }
                    pendingGroup = attrs["group-title"].orEmpty().ifEmpty { "عمومی" }
                    pendingLogo = attrs["tvg-logo"]?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                    pendingCountry = attrs["tvg-country"]?.takeIf { it.isNotBlank() }
                    pendingLang = attrs["tvg-language"]?.takeIf { it.isNotBlank() }
                    pendingId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                }

                line.startsWith("#") -> Unit

                line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true) -> {
                    val stableId = "direct_" + (pendingId ?: sha1Short("$pendingName|$line"))
                    result.add(
                        ChannelItem(
                            id = stableId,
                            name = pendingName.ifEmpty { "کانال ${result.size + 1}" },
                            category = pendingGroup,
                            logoUrl = pendingLogo,
                            country = pendingCountry,
                            sourceLanguage = pendingLang,
                            originalStreamUrl = line,
                            dubUrlTemplate = null,
                            isProxied = false,
                            dubbingEnabled = false,
                            isManualSubtitleOnly = true
                        )
                    )
                    pendingName = ""
                    pendingGroup = "عمومی"
                    pendingLogo = null
                    pendingCountry = null
                    pendingLang = null
                    pendingId = null
                }
            }
        }
        return result
    }

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}
