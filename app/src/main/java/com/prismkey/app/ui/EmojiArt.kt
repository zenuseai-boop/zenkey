package com.prismkey.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.prismkey.app.R

/**
 * The custom sticker-style emoji set (res/drawable-nodpi/emo_*.png).
 * They are only DRAWN in the keyboard (picker, suggestions, search); what gets typed into the chat is the
 * normal Unicode emoji, so every app can show it.
 */
object EmojiArt {

    private val table: List<Pair<Int, List<String>>> = listOf(
        R.drawable.emo_note to listOf("😗", "😙", "🎶"),
        R.drawable.emo_sick to listOf("😖", "🤢", "🤮", "😣"),
        R.drawable.emo_tongue to listOf("😜", "😝", "😛"),
        R.drawable.emo_devil to listOf("😈", "👿"),
        R.drawable.emo_cry to listOf("😭"),
        R.drawable.emo_scared to listOf("😱", "😨"),
        R.drawable.emo_heart to listOf("💖", "💗", "❤", "💕"),
        R.drawable.emo_wink to listOf("😉"),
        R.drawable.emo_roll to listOf("🙄", "😑", "😒"),
        R.drawable.emo_angel to listOf("😇"),
        R.drawable.emo_kiss to listOf("😘", "😚", "😍"),
        R.drawable.emo_sad to listOf("😢", "🥺", "😞", "🙁", "☹"),
        R.drawable.emo_thumb to listOf("👍"),
        R.drawable.emo_blush to listOf("😳", "😊", "☺")
    )

    private val map: Map<String, Int> = HashMap<String, Int>().also { m ->
        table.forEach { (res, list) -> list.forEach { m[it] = res } }
    }

    /** One emoji per picture, shown first in the emoji box. */
    val primary: List<String> = listOf(
        "😭", "😘", "😉", "😇", "😜", "😱", "🙄", "😈", "😢", "😳", "😖", "😗", "💖", "👍"
    )

    fun resFor(emoji: String): Int? = map[emoji.replace("\uFE0F", "")]
}

/** Draws the sticker picture when the emoji has one, otherwise the normal font glyph. */
@Composable
fun EmojiGlyph(e: String, fontSize: TextUnit, modifier: Modifier = Modifier) {
    val res = EmojiArt.resFor(e)
    if (res != null) {
        Image(
            painter = painterResource(res),
            contentDescription = e,
            modifier = modifier.size((fontSize.value * 1.12f).dp)
        )
    } else {
        Text(e, fontSize = fontSize, modifier = modifier)
    }
}
