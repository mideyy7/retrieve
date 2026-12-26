package io.github.mideyy7.recite.compose

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * How [ReciteTranscript] looks.
 *
 * @property textStyle the style of the words, including their colour
 * @property currentWordColor the colour of the word being spoken
 * @property currentWordBackground drawn behind the word being spoken
 * @property markedWordBackground drawn behind words picked out with `isMarked`, such as search matches
 * @property paragraphSpacing the space between paragraphs
 */
@Immutable
public class ReciteStyle(
    public val textStyle: TextStyle = TextStyle(fontSize = 18.sp, lineHeight = 28.sp),
    public val currentWordColor: Color = Color.White,
    public val currentWordBackground: Color = Color(0xFF3557D6),
    public val markedWordBackground: Color = Color(0x66FFC83D),
    public val paragraphSpacing: Dp = 16.dp,
)
