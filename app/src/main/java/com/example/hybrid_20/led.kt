package com.example.hybrid_20
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object TriggerState {
    var triggerHit by mutableStateOf(false)
    var ledtrig by mutableStateOf(false)
    fun waiting() {
        triggerHit = false
    }

    fun triggered() {
        triggerHit = true
    }
}
    @Composable
    fun StatusLed(
        isOn: Boolean,
        onText: String,
        offText: String,
        onColor: Color,
        offColor: Color,
        modifier: Modifier
    ) {

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {

            Box(
                modifier = Modifier
                    .size(15.dp)
                    .background(
                        color = if (isOn) Color.Green else Color.Red,
                        shape = CircleShape
                    )
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (isOn) onText else offText,
                color = Color.Gray
            )
        }
    }


