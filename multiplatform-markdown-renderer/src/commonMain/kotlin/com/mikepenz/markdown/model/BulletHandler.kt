package com.mikepenz.markdown.model

/** An interface of providing use case specific un/ordered list handling.*/
fun interface BulletHandler {
    /**
     * @param ordered Whether the item is part of an ordered list.
     * @param bullet The marker as written, without spaces, e.g. `-` or `3)`.
     * @param index The position of the item in its list, starting at 0.
     * @param listNumber The number of the first item of the list.
     */
    fun transform(ordered: Boolean, bullet: CharSequence?, index: Int, listNumber: Int, depth: Int): String
}
