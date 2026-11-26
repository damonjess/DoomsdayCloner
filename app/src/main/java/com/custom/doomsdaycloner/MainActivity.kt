package com.custom.doomsdaycloner

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val failure = DoomsdayClonerApp.initFailure
                if (failure != null) {
                    EngineErrorScreen(failure)
                } else {
                    DoomsdayDashboard()
                }
            }
        }
    }
}

@Composable
private fun EngineErrorScreen(message: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF12141A))
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Launcher engine failed to start",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFEF5350)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(text = message, fontSize = 13.sp, color = Color.White)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Slots cannot start until this is fixed. Full stack trace is logged under the DoomsdayCloner tag.",
            fontSize = 12.sp,
            color = Color(0xFFB0BEC5)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoomsdayDashboard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseInstalled by remember { mutableStateOf(AccountManager.isBaseGameInstalled(context)) }
    var allFilesAccess by remember { mutableStateOf(AccountManager.hasAllFilesAccess()) }
    var slots by remember { mutableStateOf<List<AccountSlot>>(emptyList()) }
    var busySlotId by remember { mutableStateOf<Int?>(null) }
    var editingSlot by remember { mutableStateOf<AccountSlot?>(null) }
    var sourceWarning by remember { mutableStateOf(AccountManager.sourceWarning(context)) }

    // The cloned game runs under this app's identity, so the game's permission checks
    // (notifications, media) are answered by what THIS app has been granted.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_AUDIO)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (wanted.isNotEmpty()) permissionLauncher.launch(wanted.toTypedArray())
    }

    fun refreshSlots() {
        scope.launch {
            baseInstalled = AccountManager.isBaseGameInstalled(context)
            sourceWarning = AccountManager.sourceWarning(context)
            slots = withContext(Dispatchers.IO) { AccountManager.loadAllSlots(context) }
        }
    }

    LaunchedEffect(Unit) { refreshSlots() }

    // Re-check once the user comes back from the "All files access" settings screen
    val activity = context as? ComponentActivity
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                allFilesAccess = AccountManager.hasAllFilesAccess()
                refreshSlots()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Doomsday Multi-Launcher", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (baseInstalled) "5 Isolated Accounts • Zero Ads" else "Base game not found!",
                            fontSize = 12.sp,
                            color = if (baseInstalled) Color(0xFF81C784) else Color(0xFFEF5350)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            if (!baseInstalled) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF4A1818)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Text(
                        text = "Install Doomsday: Last Survivors from the Play Store first. This launcher clones your installed copy into 5 separate sandboxes.",
                        modifier = Modifier.padding(14.dp),
                        fontSize = 13.sp,
                        color = Color.White
                    )
                }
            }

            if (baseInstalled && !allFilesAccess) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF3E2A12)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "All-files access required",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFB74D)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "The sandbox needs read access to shared storage for Doomsday's assets. Without it the cloned game stalls at \"loading shared assets\".",
                            fontSize = 13.sp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(onClick = { AccountManager.requestAllFilesAccess(context) }) {
                            Text("Allow all files access")
                        }
                    }
                }
            }

            if (baseInstalled && sourceWarning != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF3B1F1F)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Clone source may be incomplete",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEF9A9A)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = sourceWarning!!, fontSize = 13.sp, color = Color.White)
                    }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                items(slots, key = { it.userId }) { slot ->
                    val isBusy = busySlotId == slot.userId
                    SlotCard(
                        slot = slot,
                        isBusy = isBusy,
                        enabled = baseInstalled && busySlotId == null,
                        onLaunch = {
                            busySlotId = slot.userId
                            scope.launch {
                                val res = AccountManager.setupAndLaunch(slot.userId)
                                res.onFailure {
                                    Toast.makeText(context, it.message ?: "Error", Toast.LENGTH_LONG).show()
                                }
                                busySlotId = null
                                refreshSlots()
                            }
                        },
                        onRename = { editingSlot = slot },
                        onPin = { AccountManager.pinSlotToHomeScreen(context, slot) },
                        onSyncUpdate = {
                            busySlotId = slot.userId
                            scope.launch {
                                val res = AccountManager.updateClone(slot.userId)
                                Toast.makeText(
                                    context,
                                    if (res.isSuccess) "${slot.name} synced to latest game version"
                                    else res.exceptionOrNull()?.message ?: "Sync failed",
                                    Toast.LENGTH_SHORT
                                ).show()
                                busySlotId = null
                                refreshSlots()
                            }
                        }
                    )
                }
            }
        }
    }

    editingSlot?.let { slot ->
        var draftName by remember(slot) { mutableStateOf(slot.name) }
        AlertDialog(
            onDismissRequest = { editingSlot = null },
            title = { Text("Rename Slot ${slot.userId + 1}") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text("Account Name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    AccountManager.saveSlotName(context, slot.userId, draftName)
                    editingSlot = null
                    refreshSlots()
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingSlot = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SlotCard(
    slot: AccountSlot,
    isBusy: Boolean,
    enabled: Boolean,
    onLaunch: () -> Unit,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onSyncUpdate: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2229)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onLaunch)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (slot.isCloned) Color(0xFFD32F2F) else Color(0xFF37474F)),
                contentAlignment = Alignment.Center
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = Color.White
                    )
                } else {
                    Text(
                        text = "${slot.userId + 1}",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = slot.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        isBusy -> "Initializing..."
                        slot.isCloned -> "Ready • Launch"
                        else -> "Not set up • Tap to clone"
                    },
                    fontSize = 11.sp,
                    color = if (slot.isCloned) Color(0xFF81C784) else Color(0xFFB0BEC5),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Four 48dp icon buttons were squeezing the title to a few characters,
            // so the actions use a compact 36dp touch target.
            IconButton(
                onClick = onRename,
                enabled = enabled,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = "Rename",
                    tint = Color(0xFFB0BEC5),
                    modifier = Modifier.size(20.dp)
                )
            }
            if (slot.isCloned) {
                IconButton(
                    onClick = onSyncUpdate,
                    enabled = enabled,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Sync,
                        contentDescription = "Sync Game Update",
                        tint = Color(0xFF64B5F6),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(
                onClick = onPin,
                enabled = enabled,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.PushPin,
                    contentDescription = "Pin to Home Screen",
                    tint = Color(0xFFFFB74D),
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onLaunch,
                enabled = enabled,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Launch",
                    tint = Color(0xFF81C784),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}