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
    var hear: suspend (String) -> String? = { null } // writes down what the voice with a photo says
    private val ear = Mutex() // one voice at a time
    suspend fun listen(id: String) = ear.withLock { if (id !in words) hear(id)?.let { words[id] = it.take(WORDS_MOST); write(id, it) } }
    var write: (String, String) -> Unit = { _, _ -> } // remembers those words, so they are written down only once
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
