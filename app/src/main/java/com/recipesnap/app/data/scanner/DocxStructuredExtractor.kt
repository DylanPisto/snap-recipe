package com.recipesnap.app.data.scanner

import com.recipesnap.app.data.security.SafetyGuards
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

data class StructuredDocBlock(
    val text: String,
    val headingLevel: Int? = null,
    val isListItem: Boolean = false
)

object DocxStructuredExtractor {
    private val MARKDOWN_HEADING_RE = Regex("""^(#{1,4})\s+(.+?)\s*#*$""")
    private val BULLET_LIST_RE = Regex("""^(?:[•\-*·▪▫‣◦]|\d+[.)])\s+""")

    fun extractBlocksFromDocx(docxBytes: ByteArray): List<StructuredDocBlock> {
        return runCatching {
            ZipInputStream(ByteArrayInputStream(docxBytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        val xmlBytes = SafetyGuards.readBoundedBytes(
                            input = zip,
                            maxBytes = SafetyGuards.MAX_DOCX_XML_BYTES,
                            label = "Document XML",
                        )
                        return@use parseWordDocumentXml(xmlBytes)
                    }
                    entry = zip.nextEntry
                }
                emptyList()
            }
        }.getOrElse { emptyList() }
    }

    internal fun parseWordDocumentXml(xmlBytes: ByteArray): List<StructuredDocBlock> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { isXIncludeAware = false }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val bodyNodes = doc.getElementsByTagNameNS("*", "body")
        val rootElement: Element = (bodyNodes.item(0) as? Element) ?: doc.documentElement

        val blocks = mutableListOf<StructuredDocBlock>()
        collectParagraphs(rootElement, blocks)
        return blocks
    }

    private fun collectParagraphs(parent: Element, out: MutableList<StructuredDocBlock>) {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            when (elem.localName) {
                "p" -> extractParagraph(elem)?.let(out::add)
                "tbl", "tr", "tc", "sdt", "sdtContent" -> collectParagraphs(elem, out)
            }
        }
    }

    private fun extractParagraph(paragraph: Element): StructuredDocBlock? {
        var headingLevel: Int? = null
        var isListItem = false
        val textBuilder = StringBuilder()

        val children = paragraph.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val elem = child as Element
            when (elem.localName) {
                "pPr" -> {
                    val prChildren = elem.childNodes
                    for (j in 0 until prChildren.length) {
                        val prChild = prChildren.item(j)
                        if (prChild.nodeType != Node.ELEMENT_NODE) continue
                        val prElem = prChild as Element
                        when (prElem.localName) {
                            "pStyle" -> {
                                val styleVal = findAttr(prElem, "val")
                                headingLevel = mapStyleToHeadingLevel(styleVal)
                            }
                            "numPr" -> isListItem = true
                        }
                    }
                }
                else -> appendTextRuns(elem, textBuilder)
            }
        }

        val cleaned = textBuilder
            .toString()
            .replace("\uFEFF", "")
            .replace(Regex("""[ \t]+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return null

        return StructuredDocBlock(
            text = cleaned,
            headingLevel = headingLevel,
            isListItem = isListItem
        )
    }

    private fun appendTextRuns(element: Element, sb: StringBuilder) {
        when (element.localName) {
            "t" -> sb.append(element.textContent ?: "")
            "tab" -> sb.append(' ')
            "br", "cr" -> sb.append('\n')
            else -> {
                val children = element.childNodes
                for (i in 0 until children.length) {
                    val child = children.item(i)
                    if (child.nodeType == Node.ELEMENT_NODE) {
                        appendTextRuns(child as Element, sb)
                    }
                }
            }
        }
    }

    private fun findAttr(element: Element, localName: String): String? {
        val attrs = element.attributes ?: return null
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            if (attr.localName == localName || attr.nodeName.endsWith(":$localName") || attr.nodeName == localName) {
                return attr.nodeValue
            }
        }
        return null
    }

    private fun mapStyleToHeadingLevel(styleId: String?): Int? {
        val normalized = styleId?.trim()?.lowercase() ?: return null
        return when {
            normalized == "title" || normalized == "subtitle" -> 0
            normalized == "heading1" || normalized == "heading 1" || normalized == "h1" -> 1
            normalized == "heading2" || normalized == "heading 2" || normalized == "h2" -> 2
            normalized == "heading3" || normalized == "heading 3" || normalized == "h3" -> 3
            normalized == "heading4" || normalized == "heading 4" || normalized == "h4" -> 4
            else -> null
        }
    }

    fun extractBlocksFromText(rawText: String): List<StructuredDocBlock> {
        val normalized = rawText
            .replace("\uFEFF", "")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val blocks = mutableListOf<StructuredDocBlock>()
        for (rawLine in normalized.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val mdHeading = MARKDOWN_HEADING_RE.matchEntire(line)
            if (mdHeading != null) {
                val level = mdHeading.groupValues[1].length
                val title = mdHeading.groupValues[2].trim()
                if (title.isNotEmpty()) {
                    blocks.add(StructuredDocBlock(text = title, headingLevel = level, isListItem = false))
                }
            } else {
                val isList = BULLET_LIST_RE.containsMatchIn(line)
                blocks.add(StructuredDocBlock(text = line, headingLevel = null, isListItem = isList))
            }
        }
        return blocks
    }

    fun toPlainText(blocks: List<StructuredDocBlock>): String {
        return blocks.joinToString("\n") { block ->
            if (block.isListItem && !BULLET_LIST_RE.containsMatchIn(block.text)) {
                "* ${block.text}"
            } else {
                block.text
            }
        }
    }
}
