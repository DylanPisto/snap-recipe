package com.recipesnap.app.data.scanner.ocr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure-Kotlin Unigram/SentencePiece tokenizer decoder for `Xenova/trocr-small-handwritten`
 * (`tokenizer.json`).
 */
class TrOcrTokenizer(
    private val vocab: List<String>,
) {
    fun decode(tokenIds: List<Int>): String {
        if (tokenIds.isEmpty() || vocab.isEmpty()) return ""
        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id in SPECIAL_TOKEN_IDS) continue
            if (id in vocab.indices) {
                sb.append(vocab[id])
            }
        }
        return sb.toString()
            .replace(METASPACE, ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    val vocabSize: Int get() = vocab.size

    companion object {
        const val BOS_TOKEN_ID = 0
        const val PAD_TOKEN_ID = 1
        const val EOS_TOKEN_ID = 2
        const val DECODER_START_TOKEN_ID = 2
        const val UNK_TOKEN_ID = 3
        const val MASK_TOKEN_ID = 64001

        private val SPECIAL_TOKEN_IDS = setOf(
            BOS_TOKEN_ID,
            PAD_TOKEN_ID,
            EOS_TOKEN_ID,
            UNK_TOKEN_ID,
            MASK_TOKEN_ID,
        )
        private const val METASPACE = '\u2581'
        private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

        fun fromTokenizerJson(jsonText: String): TrOcrTokenizer {
            val root = Json.parseToJsonElement(jsonText).jsonObject
            val model = root["model"]?.jsonObject
                ?: error("Missing 'model' section in tokenizer.json")
            val vocabArray = model["vocab"]?.jsonArray
                ?: error("Missing 'model.vocab' array in tokenizer.json")

            val pieces = ArrayList<String>(vocabArray.size)
            for (entry in vocabArray) {
                val arr = entry.jsonArray
                val token = arr.firstOrNull()?.jsonPrimitive?.content.orEmpty()
                pieces.add(token)
            }
            return TrOcrTokenizer(pieces)
        }
    }
}
