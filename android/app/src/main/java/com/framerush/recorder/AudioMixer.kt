package com.framerush.recorder

object AudioMixer {
    fun mix(game: Int, microphone: Int, hasGame: Boolean, hasMic: Boolean): Short {
        val sample = if (hasGame && hasMic) (game + microphone) / 2 else game + microphone
        return sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}
