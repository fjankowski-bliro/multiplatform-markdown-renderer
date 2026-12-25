@file:JsModule("mdast-util-from-markdown")

package com.mikepenz.markdown.micromark

import kotlin.js.JsAny
import kotlin.js.JsModule

internal external fun fromMarkdown(value: String, options: JsAny): MdastNode
