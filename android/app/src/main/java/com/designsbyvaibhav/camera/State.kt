package com.designsbyvaibhav.camera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// What the screens show and what they can ask for. MainActivity fills it in.
class State(val store: Store) {
    val shots = mutableStateListOf<Shot>() // newest first
    val waiting = mutableStateListOf<String>() // ids of photos that are not in storage yet
    val voices = mutableStateListOf<String>() // ids of photos with a voice
    var wave: suspend (String) -> Wave? = { null } // what the voice with a photo looks like
    val words = mutableStateMapOf<String, String>() // what the voices say, as far as the phone could write it down
    var remembered: suspend (String) -> Said? = { null } // what was written down before
    var hear: suspend (String) -> Said? = { null } // writes down what the voice with a photo says
    private val ear = Mutex() // one voice at a time
    private val heard = HashSet<String>()
    // Words that may not be whole can be used right away, but each time the app runs they get one more try.
    suspend fun listen(id: String) {
        if (id in heard) return
        val had = remembered(id); if (had != null) words[id] = fit(had.words)
        ear.withLock {
            if (id in heard) return
            if (had?.whole != true) { val new = hear(id); val best = better(had, new) ?: return; words[id] = fit(best.words); if (new != null) write(id, best) }
            heard.add(id)
        }
    }
    var write: (String, Said) -> Unit = { _, _ -> } // remembers those words; once they are whole, they aren't written down again
    var keepPoster: suspend (Shot, String) -> Unit = { _, _ -> } // saves a poster with them to the phone
    var recording by mutableStateOf(false)
    var seconds by mutableIntStateOf(0) // how long it has been recording
    val left get() = VOICE_MOST - seconds // what the shutter shows: it counts down
    var beats by mutableIntStateOf(0) // how many levels there have been
    val levels = mutableStateListOf<Float>() // how loud it was, 0 to 1, newest last
    var gallery by mutableStateOf(false)
    var film by mutableIntStateOf(0)
    var live by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var stays by mutableStateOf(false) // a message about the camera stays until it is solved
    var glad by mutableStateOf(false) // good news is written in blue, the rest in red
    var said by mutableIntStateOf(0)
    var still by mutableStateOf(false) // the phone is set to skip animations

    fun hear(level: Float) { levels.add(level); if (levels.size > 200) levels.removeAt(0); beats++ }
    fun say(what: String, stay: Boolean = false, glad: Boolean = false) { message = what; stays = stay; this.glad = glad; said++ }
    fun hush() { message = null }
}
