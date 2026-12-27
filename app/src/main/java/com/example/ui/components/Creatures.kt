package com.example.ui.components

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R

/** A creature is assets/models/<id>.bin and .jpg plus its front picture. */
data class Creature(val id: String, val name: String, val picture: Int)

object Creatures {
    val all = listOf(Creature("butterfly", "BUTTERFLY", R.drawable.creature_butterfly))
    fun find(id: String) = all.firstOrNull { it.id == id }
    val pets = listOf(
        Creature("coyote", "COYOTE", R.drawable.creature_coyote),
        Creature("robin", "ROBIN", R.drawable.creature_robin)
    )
    fun findPet(id: String) = pets.firstOrNull { it.id == id }

    /** The room sends one string per player: weapon id, then the chosen creature. */
    fun tag(weaponId: String): String {
        val id = GameSettings.creature
        return if (find(id) == null) weaponId else weaponId.substringBefore('~') + "~" + id
    }
    fun fromTag(tag: String) = find(tag.substringAfter('~', ""))
}

/** Drag to turn all the way round, pinch to zoom. */
@Composable
fun CreatureViewer(creature: Creature, modifier: Modifier = Modifier) {
    var dragX by remember(creature.id) { mutableFloatStateOf(0f) }
    var dragY by remember(creature.id) { mutableFloatStateOf(0f) }
    var zoom by remember(creature.id) { mutableFloatStateOf(1f) }
    key(creature.id) {
        AndroidView(
            factory = { Gun3DView(it, creature.id) },
            update = { it.setPose(dragX * 0.01f, dragY * 0.008f, zoom) },
            modifier = modifier.pointerInput(creature.id) {
                detectTransformGestures { _, pan, pinch, _ ->
                    dragX += pan.x
                    dragY = (dragY + pan.y).coerceIn(-50f, 50f)
                    zoom = (zoom * pinch).coerceIn(0.7f, 1.1f)
                }
            }
        )
    }
}
