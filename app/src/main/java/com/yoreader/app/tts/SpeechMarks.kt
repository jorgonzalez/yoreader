package com.yoreader.app.tts

/** Making sense of the word marks a speech engine gives while writing audio to a file. */
object SpeechMarks {
    /**
     * Each word's (audio frame, character offset), from the engine's (start, frame)
     * marks for a text of [textLength] characters and audio of [frames] frames at
     * [sampleRate]; null when they can't place words.
     *
     * Engines differ: some give none or one, and Google's swaps the two numbers when
     * writing to a file. The order that fits (offsets within the text, frames rising and
     * within the audio) is used, the documented one first.
     */
    fun words(marks: List<Pair<Int, Int>>, textLength: Int, sampleRate: Int, frames: Long): List<Pair<Int, Int>>? {
        if (marks.size < 2 || sampleRate <= 0) return null
        val documented = marks.map { (start, frame) -> frame to start }
        val swapped = marks.map { (start, frame) -> start to frame }
        return listOf(documented, swapped).firstOrNull { fits(it, textLength, frames) }
    }

    private fun fits(words: List<Pair<Int, Int>>, textLength: Int, frames: Long): Boolean =
        words.all { (frame, offset) -> offset in 0..textLength && frame >= 0 && frame <= frames } &&
            words.zipWithNext().all { (a, b) -> b.first >= a.first && b.second >= a.second } &&
            words.last().first > words.first().first && words.last().second > words.first().second
}
