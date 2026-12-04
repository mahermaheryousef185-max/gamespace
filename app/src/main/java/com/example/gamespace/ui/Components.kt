package com.example.gamespace.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ModeChip(modifier: Modifier, title: String, sub: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape)
            .background(if (selected) accent.copy(alpha = 0.18f) else CardBg)
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else CardBorder, shape)
            .clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = if (selected) accent else Color.White, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(sub, color = TextDim, fontSize = 10.sp, textAlign = TextAlign.Center)
    }
}

/** بطاقة عامة بإطار ملوّن؛ المحتوى يُرتَّب عموديًا. */
@Composable
fun GameCard(
    modifier: Modifier = Modifier,
    accent: Color = CardBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(CardBg)
            .border(1.dp, accent.copy(alpha = 0.6f), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

/** بطاقة إحصائية (رام / بطارية) مع شريط تقدّم. */
@Composable
fun StatCard(modifier: Modifier, title: String, value: String, sub: String, fraction: Float, color: Color) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(CardBg).border(1.dp, CardBorder, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = TextDim, fontSize = 11.sp)
        Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Text(sub, color = TextDim, fontSize = 11.sp)
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(CardBorder)) {
            Box(
                Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                    .clip(RoundedCornerShape(50)).background(color)
            )
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun MiniStat(modifier: Modifier, label: String, value: String, color: Color) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.clip(shape).background(Color(0xFF1A1A22)).border(1.dp, CardBorder, shape).padding(8.dp)) {
        Text(label, color = TextDim, fontSize = 10.sp)
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

fun tempColor(t: Float, warn: Float, hot: Float) = when {
    t >= hot -> NeonRed
    t >= warn -> NeonAmber
    else -> NeonCyan
}
