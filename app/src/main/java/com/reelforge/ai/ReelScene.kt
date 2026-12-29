package com.reelforge.ai

data class ReelScene(
    val number: Int,
    val timecode: String,
    val heading: String,
    val voiceover: String,
    val visual: String,
    val caption: String
)
