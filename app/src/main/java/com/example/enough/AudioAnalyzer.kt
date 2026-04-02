package com.example.enough

import java.util.*
import kotlin.collections.ArrayList

object AudioAnalyzer {

    data class Result(
        var wordsPerMinute: Double = 0.0,
        var fillerCount: Int = 0,
        var fillerMap: MutableMap<String, Int> = mutableMapOf(),
        var confidenceScore: Double = 0.0,
        var tone: String = "",
        var feedback: String = "",
        var positiveWordCount: Int = 0,
        var negativeWordCount: Int = 0,
        var repetitionCount: Int = 0
    )

    private val FILLERS = listOf("um", "uh", "like", "you know", "so", "actually", "basically")
    private val POSITIVE_WORDS = setOf("great", "excellent", "success", "achieved", "amazing", "wonderful", "benefit", "improve", "positive")
    private val NEGATIVE_WORDS = setOf("problem", "issue", "failed", "difficult", "challenge", "bad", "mistake", "unable", "negative")

    fun analyze(transcript: String, durationSec: Double, confidences: FloatArray?): Result {
        val r = Result()

        val words = if (transcript.trim().isEmpty()) emptyArray() else transcript.trim().split("\\s+".toRegex()).toTypedArray()
        val wordCount = words.size
        r.wordsPerMinute = (wordCount / durationSec) * 60.0

        analyzeWordChoice(words, r)
        analyzeRepetition(words, r)

        if (confidences != null && confidences.isNotEmpty()) {
            var sum = 0f
            for (c in confidences) sum += c
            r.confidenceScore = (sum / confidences.size).toDouble()
        } else {
            r.confidenceScore = 0.8
        }

        r.tone = when {
            r.wordsPerMinute > 160 -> "Fast"
            r.wordsPerMinute < 100 -> "Slow"
            else -> "Balanced"
        }

        r.feedback = generateFeedback(r)
        return r
    }

    private fun analyzeWordChoice(words: Array<String>, r: Result) {
        r.fillerMap = mutableMapOf()
        var fillers = 0
        var positive = 0
        var negative = 0

        for (w in words) {
            val lw = w.lowercase(Locale.US).replace("[^a-z]".toRegex(), "")
            if (FILLERS.contains(lw)) {
                fillers++
                r.fillerMap[lw] = r.fillerMap.getOrDefault(lw, 0) + 1
            }
            if (POSITIVE_WORDS.contains(lw)) {
                positive++
            }
            if (NEGATIVE_WORDS.contains(lw)) {
                negative++
            }
        }
        r.fillerCount = fillers
        r.positiveWordCount = positive
        r.negativeWordCount = negative
    }

    private fun analyzeRepetition(words: Array<String>, r: Result) {
        val wordFrequencies = words.map { it.lowercase(Locale.US) }.groupingBy { it }.eachCount()
        r.repetitionCount = wordFrequencies.values.count { it > 2 } // Count words repeated more than twice
    }

    private fun generateFeedback(r: Result): String {
        val fb = StringBuilder()
        var issuesFound = false

        if (r.fillerCount > 0) {
            issuesFound = true
            fb.append("- You used ${r.fillerCount} filler words. Try to be more conscious of them.\n")
        }

        if (r.tone != "Balanced") {
            issuesFound = true
            fb.append("- Your pace is ${r.tone.lowercase()}. ")
            if (r.tone == "Fast") {
                fb.append("Speaking a bit slower can improve clarity.\n")
            } else {
                fb.append("A slightly faster pace could make your speech more engaging.\n")
            }
        }

        if (r.repetitionCount > 0) {
            issuesFound = true
            fb.append("- You repeated certain words frequently. Try using synonyms to diversify your vocabulary.\n")
        }

        if (r.positiveWordCount > r.negativeWordCount) {
            fb.append("- Your tone seems positive, which is great for engaging an audience.\n")
        } else if (r.negativeWordCount > r.positiveWordCount) {
            fb.append("- Your speech contains some negative language. Be mindful of your word choice to maintain a positive tone.\n")
        }

        fb.append("- Confidence: ${String.format(Locale.US, "%.0f", r.confidenceScore * 100)}%.\n")

        if (!issuesFound) {
            fb.append("- Overall, a solid delivery. Keep practicing to build on this foundation.")
        }

        return fb.toString()
    }

    fun generatePrompts(analysisResult: Result, transcript: String, count: Int): List<String> {
        val topic = extractTopic(transcript)
        val potentialPrompts = mutableListOf<Pair<String, Int>>()

        // Create a pool of potential prompts with priorities
        if (analysisResult.tone == "Fast") {
            potentialPrompts.add(String.format("Try explaining '%s' again, but focus on speaking more deliberately. Take pauses after important points.", topic) to 10)
        }
        if (analysisResult.tone == "Slow") {
            potentialPrompts.add(String.format("Re-explain '%s', but this time, vary your pace. Try speeding up for exciting parts and slowing down for emphasis.", topic) to 10)
        }

        val mostCommonFiller = analysisResult.fillerMap.maxByOrNull { it.value }?.key
        if (analysisResult.fillerCount > 5 && mostCommonFiller != null) {
            potentialPrompts.add(String.format("You used the word '%s' often. Try to deliver your message about '%s' without relying on it.", mostCommonFiller, topic) to 9)
        } else if (analysisResult.fillerCount > 0) {
            potentialPrompts.add(String.format("Practice speaking about '%s' while being mindful of filler words like 'um' and 'like'.", topic) to 7)
        }

        if (analysisResult.repetitionCount > 3) {
            potentialPrompts.add(String.format("You repeated some phrases. Explain '%s' again, but challenge yourself to use different words.", topic) to 8)
        }

        if (analysisResult.confidenceScore < 0.7) {
            potentialPrompts.add(String.format("Deliver your points on '%s' with a stronger, more confident voice. Imagine you are the leading expert.", topic) to 8)
        }
        
        // Sort by priority and take the top prompts
        potentialPrompts.sortByDescending { it.second }
        val prompts = potentialPrompts.map { it.first }.toMutableList()

        // Add generic prompts if we still need more
        val genericTemplates = arrayListOf(
            "Summarize the key takeaways about %s in 30 seconds.",
            "If you were explaining %s to a complete beginner, what would you say?",
            "What is the most critical aspect of %s, and why?",
            "Tell a short story or give an example related to %s.",
            "Argue for the importance of %s in one minute."
        )

        genericTemplates.shuffle(Random())
        var i = 0
        while (prompts.size < count && i < genericTemplates.size) {
            val prompt = String.format(genericTemplates[i], topic)
            if (!prompts.contains(prompt)) {
                prompts.add(prompt)
            }
            i++
        }

        if (prompts.isEmpty()) {
            prompts.add(String.format("Your delivery was strong. For your next challenge, try to present on '%s' from a completely different perspective.", topic))
        }

        return prompts.take(count)
    }

    private val STOPWORDS = hashSetOf(
        "the","and","for","with","that","this","have","from","are","was","were","but","not",
        "you","your","they","their","his","her","she","he","it","a","an","in","on","at","to",
        "is","of","be","as","i","me","my","we","our","us","do","does","did","so","about",
        "can","could","should","would","may","might","will","shall","been","being","or","if",
        "which","what","when","where","how","who","whom","why","than","then","also"
    )

    private val CUES = listOf(
        "about", "on", "regarding", "related to", "concerning", "on the topic of", "topic"
    )

    private fun extractTopic(transcript: String?): String {
        if (transcript == null || transcript.isBlank()) return "the topic"
        val cleaned = transcript.trim().lowercase(Locale.US).replace("[^a-z0-9\\s]".toRegex(), " ").replace("\\s+".toRegex(), " ").trim()
        if (cleaned.isEmpty()) return "the topic"

        val words = cleaned.split("\\s+".toRegex())
        
        // 1. Look for phrases after cue words
        val cueTopic = findAfterCue(cleaned)
        if (cueTopic != null && cueTopic.isNotEmpty()) return cueTopic

        // 2. Find the most frequent two-word phrase (bigram)
        if (words.size >= 2) {
            val bigramFreq = words.windowed(2, 1).map { it.joinToString(" ") }
                .filter { bigram -> bigram.split(" ").all { word -> !STOPWORDS.contains(word) && word.length > 2 } }
                .groupingBy { it }.eachCount()

            val topBigram = bigramFreq.maxByOrNull { it.value }
            if (topBigram != null && topBigram.value > 1) {
                return topBigram.key
            }
        }

        // 3. Fallback to the most frequent single word
        val wordFreq = words.filter { !STOPWORDS.contains(it) && it.length > 3 }.groupingBy { it }.eachCount()
        val topWord = wordFreq.maxByOrNull { it.value }?.key
        if (topWord != null) return topWord

        // 4. Final fallback
        return words.firstOrNull { !STOPWORDS.contains(it) } ?: "the topic"
    }

    private fun findAfterCue(text: String): String? {
        for (cue in CUES) {
            val cuePhrase = " $cue "
            val startIndex = text.indexOf(cuePhrase)
            if (startIndex != -1) {
                val after = text.substring(startIndex + cuePhrase.length).trim()
                val parts = after.split("\\s+".toRegex()).filter { !STOPWORDS.contains(it) && it.length > 1 }
                if (parts.isNotEmpty()) {
                    return parts.take(2).joinToString(" ")
                }
            }
        }
        return null
    }
}