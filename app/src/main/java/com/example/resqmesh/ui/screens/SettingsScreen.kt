package com.example.resqmesh.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.resqmesh.service.MeshManager
import com.example.resqmesh.ui.theme.ResQmeshTheme
import com.example.resqmesh.util.ResQStorage
import com.example.resqmesh.util.QrGenerator
import kotlinx.coroutines.launch

@Composable
fun ProfileSettingsSection(
    onScanClick: () -> Unit,
    onResetProfile: () -> Unit,
    scanResult: String? = null
) {
    val context = LocalContext.current
    val storage = remember { ResQStorage(context) }
    val userName by storage.userName.collectAsState(initial = "Loading...")
    val scope = rememberCoroutineScope()
    
    var showQrDialog by remember { mutableStateOf(false) }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var newNameInput by remember { mutableStateOf("") }

    LaunchedEffect(scanResult) {
        if (scanResult != null) {
            Toast.makeText(context, "Trust Established with: ${scanResult.replace("ResQmesh:", "")}", Toast.LENGTH_LONG).show()
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(text = "Your Off-Grid Identity", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Display Name", fontSize = 12.sp, color = Color.Gray)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = userName ?: "Not Set", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = {
                        newNameInput = userName ?: ""
                        showEditNameDialog = true
                    }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Name", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                
                if (scanResult != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "Recent Handshake", fontSize = 12.sp, color = Color.Gray)
                    Text(text = "Trusted Peer Verified", fontSize = 14.sp, color = Color(0xFF4CAF50))
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = { showQrDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Show My Trust ID (QR)")
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onScanClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Scan Peer QR Code")
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = { showClearAllDialog = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) {
            Text("Clear All Chat History")
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = {
                scope.launch {
                    storage.clearAll()
                    MeshManager.activeUserName = "User"
                    Toast.makeText(context, "Logged out. Redirecting to Profile Setup...", Toast.LENGTH_SHORT).show()
                    onResetProfile()
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            shape = MaterialTheme.shapes.medium
        ) {
            Icon(Icons.Default.ExitToApp, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Logout & Change Profile Name", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }

    if (showEditNameDialog) {
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text("Edit Display Name", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newNameInput,
                    onValueChange = { newNameInput = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newNameInput.trim()
                        if (trimmed.isNotBlank()) {
                            scope.launch {
                                storage.saveProfile(trimmed, "User")
                                MeshManager.activeUserName = trimmed
                                showEditNameDialog = false
                                Toast.makeText(context, "Name updated to $trimmed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            title = { Text("Clear All Chat History", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to permanently delete all messages and chat logs from this device?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        com.example.resqmesh.data.repository.ChatRepository.clearAllMessages()
                        showClearAllDialog = false
                        Toast.makeText(context, "All chat history cleared", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Clear All", color = Color.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showQrDialog) {
        QrCodeDialog(
            name = userName ?: "User",
            onDismiss = { showQrDialog = false }
        )
    }
}

@Composable
fun QrCodeDialog(name: String, onDismiss: () -> Unit) {
    val qrBitmap = remember { QrGenerator.generateQrCode("ResQmesh:$name") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = "Scan to Trust", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(text = "Other phones scan this to establish a secure link.", fontSize = 12.sp, color = Color.Gray)
                
                Spacer(modifier = Modifier.height(24.dp))
                
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "My QR Code",
                    modifier = Modifier.size(250.dp)
                )
                
                Spacer(modifier = Modifier.height(24.dp))
                
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    }
}
