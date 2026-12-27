package com.retrotab.game

import android.content.Context
import android.util.Log
import com.retrotab.library.Console
import org.json.JSONObject
import java.io.File

/**
 * Touch control configurations of a console, in filesDir/controls/<CONSOLE>.json.
 * Slot 0 is the built-in layout, which cannot be changed; slots 1..[SLOTS] belong to the user.
 * The active slot is the last one used on that console.
 */
class ControlsStore(context: Context, private val console: Console) {

    /** [name] is null until the user renames the slot. */
    private data class Slot(val name: String?, val placements: Map<String, Placement>)

    private val file = File(context.filesDir, "controls/${console.name}.json")
    private val slots = arrayOfNulls<Slot>(SLOTS + 1)

    var active = DEFAULT_SLOT
        private set

    init {
        if (file.exists()) {
            // A damaged file must not prevent the game from starting: fall back to the built-in layout.
            runCatching { read(JSONObject(file.readText())) }.onFailure {
                Log.w("RetroTab", "Unreadable controls file: ${file.name}", it)
                slots.fill(null)
                active = DEFAULT_SLOT
            }
        }
    }

    fun exists(slot: Int) = slot == DEFAULT_SLOT || slots[slot] != null

    fun name(slot: Int): String? = slots[slot]?.name

    /** Placement of every group; the groups missing from the file use the default one. */
    fun placements(slot: Int = active): Map<String, Placement> =
        PadLayouts.defaults(console) + slots[slot]?.placements.orEmpty()

    fun select(slot: Int) {
        require(exists(slot)) { "Empty slot $slot" }
        active = slot
        write()
    }

    /** Stores the placements in the slot and makes it the active one. */
    fun save(slot: Int, placements: Map<String, Placement>) {
        require(slot in 1..SLOTS) { "Slot $slot cannot be changed" }
        slots[slot] = Slot(slots[slot]?.name, placements)
        active = slot
        write()
    }

    /** A blank name restores the standard one. */
    fun rename(slot: Int, name: String) {
        val current = requireNotNull(slots[slot]) { "Empty slot $slot" }
        slots[slot] = current.copy(name = name.trim().take(MAX_NAME).ifEmpty { null })
        write()
    }

    private fun read(json: JSONObject) {
        val groups = PadLayouts.groups(console).map { it.id }
        val saved = json.getJSONObject("slots")
        for (slot in 1..SLOTS) {
            val s = saved.optJSONObject(slot.toString()) ?: continue
            val placements = s.getJSONObject("groups")
            slots[slot] = Slot(
                name = s.optString("name").ifEmpty { null },
                placements = groups.mapNotNull { id ->
                    placements.optJSONObject(id)?.let { id to readPlacement(it) }
                }.toMap(),
            )
        }
        active = json.optInt("active").takeIf { it in 0..SLOTS && exists(it) } ?: DEFAULT_SLOT
    }

    private fun readPlacement(o: JSONObject) = Placement(
        o.getDouble("x").toFloat(), o.getDouble("y").toFloat(), o.getDouble("scale").toFloat(),
    )

    private fun write() {
        val saved = JSONObject()
        for (slot in 1..SLOTS) {
            val s = slots[slot] ?: continue
            val groups = JSONObject()
            s.placements.forEach { (id, p) ->
                groups.put(id, JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble()).put("scale", p.scale.toDouble()))
            }
            saved.put(slot.toString(), JSONObject().put("name", s.name.orEmpty()).put("groups", groups))
        }
        val json = JSONObject().put("active", active).put("slots", saved)
        SaveManager.writeAtomic(file, json.toString().toByteArray())
    }

    companion object {
        const val DEFAULT_SLOT = 0
        const val SLOTS = 4
        const val MAX_NAME = 24
    }
}
