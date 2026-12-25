package com.mikepenz.markdown.micromark

import kotlin.js.JsAny
import kotlin.js.JsArray
import kotlin.js.js

/** All properties of the [node types](https://github.com/syntax-tree/mdast) that are used, `null` if a type doesn't have them. */
internal external interface MdastNode : JsAny {
    val type: String
    val position: MdastPosition?
    val children: JsArray<MdastNode>?
    val value: String?
    val depth: Int?
    val ordered: Boolean?
    val start: Int?
    val checked: Boolean?
    val lang: String?
    val meta: String?
    val url: String?
    val alt: String?
    val label: String?
}

internal external interface MdastPosition : JsAny {
    val start: MdastPoint
    val end: MdastPoint
}

internal external interface MdastPoint : JsAny {
    val offset: Int
}

internal fun gfmOptions(): JsAny = js("({ singleTilde: false })")

/** Footnotes are turned off, as there is no node for them. */
internal fun parserOptions(gfm: JsAny, gfmFromMarkdown: JsAny): JsAny = js(
    """({
        extensions: [gfm, { disable: { null: ['gfmFootnoteDefinition', 'gfmFootnoteCall', 'gfmPotentialFootnoteCall'] } }],
        mdastExtensions: [gfmFromMarkdown]
    })""",
)
