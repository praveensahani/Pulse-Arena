package com.example.ui.components

/** A player's tag is "gun~level~team"; team is empty in Free For All. */
object Teams {
    fun of(tag: String?) = tag?.split('~')?.getOrNull(2).orEmpty()
}
