package com.designsbyvaibhav.camera

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// What the screens show and what they can ask for. MainActivity fills it in.
class State(val store: Store) {
    val shots = mutableStateListOf<Shot>() // newest first
    val waiting = mutableStateListOf<String>() // ids of photos that are not in storage yet
    val voices = mutableStateListOf<String>() // ids of photos with a voice
    var recording by mutableStateOf(false)
    var seconds by mutableIntStateOf(0) // how long it has been recording
    val levels = mutableStateListOf<Float>() // how loud it was, 0 to 1, newest last
    var gallery by mutableStateOf(false)
    var film by mutableIntStateOf(0)
    var live by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var stays by mutableStateOf(false) // a message about the camera stays until it is solved
    var said by mutableIntStateOf(0)
    var still by mutableStateOf(false) // the phone is set to skip animations

    fun say(what: String, stay: Boolean = false) { message = what; stays = stay; said++ }
    fun hush() { message = null }
}
