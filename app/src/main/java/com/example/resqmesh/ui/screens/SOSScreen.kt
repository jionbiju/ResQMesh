package com.example.resqmesh.ui.screens

import android.content.Context
import android.location.LocationManager
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.resqmesh.data.repository.ChatRepository
import com.example.resqmesh.domain.models.ChatMessage
import com.example.resqmesh.service.GattClientManager
import com.example.resqmesh.service.MeshManager
import com.example.resqmesh.ui.theme.ResQmeshTheme
import com.example.resqmesh.util.DiscoveredPeer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun SOSScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clientManager = remember { GattClientManager(context) }
    val scanner = MeshManager.getScanner()
    val peers by (scanner?.foundPeers ?: MutableStateFlow(emptyList<DiscoveredPeer>())).collectAsState()

    var isBroadcasting by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scale"
    )
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1A1A1A)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.padding(top = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "BROADCASTING SOS",
                color = Color.Red,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Your emergency signal is being sent to everyone nearby.",
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp).padding(top = 8.dp)
            )
        }

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(300.dp)) {
            Box(
                modifier = Modifier
                    .size(150.dp)
                    .scale(scale)
                    .background(Color.Red.copy(alpha = alpha), CircleShape)
            )
            Surface(
                shape = CircleShape,
                color = Color.Red,
                modifier = Modifier.size(100.dp)
            ) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .padding(bottom = 48.dp)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Button(
                onClick = {
                    if (isBroadcasting) return@Button
                    isBroadcasting = true

                    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    var locationText = "GPS: N/A"
                    try {
                        val lastLoc = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                            ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                        if (lastLoc != null) {
                            val lat = String.format("%.3f", lastLoc.latitude)
                            val lon = String.format("%.3f", lastLoc.longitude)
                            locationText = "Lat $lat, Lon $lon"
                        }
                    } catch (e: SecurityException) {
                        e.printStackTrace()
                    }

                    val shortId = UUID.randomUUID().toString().take(8)
                    val bleText = "🚨 SOS Medical Help! $locationText"
                    val loraText = "SOS Medical Help! $locationText"

                    // 1. Save local outgoing message
                    ChatRepository.addMessage(
                        ChatMessage(
                            messageId = shortId,
                            senderId = "ME",
                            destinationId = "BROADCAST",
                            text = bleText,
                            isFromMe = true,
                            timestamp = System.currentTimeMillis(),
                            ttl = 3,
                            isEmergency = true
                        )
                    )

                    // 2. Broadcast via LoRa Transceiver (repeated 3 times 4.5s apart for max reliability)
                    val loraQueued = MeshManager.getLoraManager()?.sendLoraMessage(
                        text = loraText,
                        destinationId = "BROADCAST",
                        isEmergency = true,
                        existingMessageId = shortId,
                        repeatCount = 3
                    ) ?: false

                    // 3. Broadcast via Direct BLE if nearby peers exist
                    val activeBlePeers = peers.filter { it.isDirectBle }.map { it.id }
                    if (activeBlePeers.isNotEmpty()) {
                        clientManager.broadcastToAll(activeBlePeers, bleText, isEmergency = true)
                    }

                    val toastMsg = when {
                        loraQueued && activeBlePeers.isNotEmpty() -> "🚨 SOS sent via BLE + LoRa (3x Redundant)"
                        loraQueued -> "🚨 SOS queued to LoRa node (3x Redundant)"
                        activeBlePeers.isNotEmpty() -> "🚨 SOS sent via BLE (LoRa node offline)"
                        else -> "SOS saved locally ($locationText)"
                    }
                    Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()

                    scope.launch {
                        delay(2500)
                        isBroadcasting = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                enabled = !isBroadcasting
            ) {
                if (isBroadcasting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.Black)
                } else {
                    Text("I Need Medical Help")
                }
            }

            OutlinedButton(
                onClick = onBackClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = ButtonDefaults.outlinedButtonBorder.copy(width = 2.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Cancel SOS")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun SOSScrennPreview() {
    ResQmeshTheme() { SOSScreen { } }
}
